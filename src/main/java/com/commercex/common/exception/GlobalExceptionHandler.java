package com.commercex.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Turns every error into an RFC 9457 "problem detail" JSON response:
 * <pre>
 * { "type": "about:blank", "title": "Not Found", "status": 404,
 *   "detail": "User not found with id: ...", "instance": "/api/v1/users/..." }
 * </pre>
 * Extending {@link ResponseEntityExceptionHandler} gives the standard Spring MVC errors
 * (unknown route, wrong HTTP method, malformed UUID in the path, ...) the same shape.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    // Covers UserNotFoundException and future module-specific "not found" errors
    @ExceptionHandler(NotFoundException.class)
    public ProblemDetail handleNotFound(NotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    // Covers DuplicateUsernameException, DuplicateEmailException, ...
    @ExceptionHandler(ConflictException.class)
    public ProblemDetail handleConflict(ConflictException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    // A database constraint caught what the service checks missed, e.g. two concurrent
    // requests registering the same email. The database message contains the conflicting
    // value (personal data), so only the constraint name is logged, and nothing is sent.
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        ConstraintViolationException violation = findCause(ex, ConstraintViolationException.class);
        log.warn("Data integrity violation on constraint '{}'",
                violation != null ? violation.getConstraintName() : "unknown");
        return problem(HttpStatus.CONFLICT, "The request conflicts with existing data", request);
    }

    // Last resort: log the full details, return a generic message
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected error", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", request);
    }

    // @Valid failed on a request body: list every invalid field
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Validation failed");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    // The body could not be read. An unknown enum value (e.g. "status": "DELETED") is
    // reported like a validation error, naming the field and the allowed values. Anything
    // else (broken JSON, wrong types) gets a generic message: the parser's own message
    // would expose internal class names.
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problem;
        InvalidFormatException invalidValue = findCause(ex, InvalidFormatException.class);
        if (invalidValue != null && invalidValue.getTargetType() != null && invalidValue.getTargetType().isEnum()) {
            String field = invalidValue.getPath().stream()
                    .map(JacksonException.Reference::getPropertyName)
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining("."));
            String allowed = Arrays.toString(invalidValue.getTargetType().getEnumConstants());
            problem = ProblemDetail.forStatusAndDetail(status, "Validation failed");
            problem.setProperty("errors", Map.of(field, "must be one of " + allowed));
        } else {
            problem = ProblemDetail.forStatusAndDetail(status, "Malformed request body");
        }
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    // Every response built by the base class passes through here: add the request path
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body,
                                                             HttpHeaders headers,
                                                             HttpStatusCode statusCode,
                                                             WebRequest request) {
        if (body instanceof ProblemDetail problem && problem.getInstance() == null
                && request instanceof ServletWebRequest servletRequest) {
            problem.setInstance(URI.create(servletRequest.getRequest().getRequestURI()));
        }
        return super.handleExceptionInternal(ex, body, headers, statusCode, request);
    }

    private static ProblemDetail problem(HttpStatus status, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setInstance(URI.create(request.getRequestURI()));
        return problem;
    }

    // Exceptions arrive wrapped (Spring -> Hibernate -> JDBC); search the whole cause chain
    private static <T extends Throwable> T findCause(Throwable ex, Class<T> type) {
        for (Throwable current = ex; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
        }
        return null;
    }
}
