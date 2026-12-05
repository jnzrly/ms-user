package com.commercex.common.exception;

import com.commercex.user.entity.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import tools.jackson.databind.exc.InvalidFormatException;

import java.net.URI;
import java.sql.SQLException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for branches the HTTP tests cannot reach or observe: what is written to the log,
 * and parser errors that the current DTOs never produce but a future DTO will.
 * Protected handler methods are called directly (same package).
 */
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private static final String PATH = "/api/v1/users";

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest servletRequest = new MockHttpServletRequest("POST", PATH);
    private final ServletWebRequest webRequest =
            new ServletWebRequest(servletRequest, new MockHttpServletResponse());

    // --- database constraint violations --------------------------------------------------

    @Test
    void handleDataIntegrity_logsConstraintNameButNotTheConflictingValue(CapturedOutput output) {
        var cause = new org.hibernate.exception.ConstraintViolationException(
                "could not execute statement",
                new SQLException("duplicate key value violates unique constraint \"uk_users_email\" "
                        + "Detail: Key (email)=(john@example.com) already exists."),
                "uk_users_email");

        ProblemDetail problem = handler.handleDataIntegrity(
                new DataIntegrityViolationException("could not execute statement", cause), servletRequest);

        assertThat(problem.getStatus()).isEqualTo(409);
        assertThat(problem.getDetail()).isEqualTo("The request conflicts with existing data");
        assertThat(problem.getInstance()).isEqualTo(URI.create(PATH));
        assertThat(output).contains("Data integrity violation on constraint 'uk_users_email'")
                .doesNotContain("john@example.com");
    }

    @Test
    void handleDataIntegrity_logsUnknownWhenNoConstraintIsKnown(CapturedOutput output) {
        handler.handleDataIntegrity(new DataIntegrityViolationException("value too long"), servletRequest);

        assertThat(output).contains("Data integrity violation on constraint 'unknown'");
    }

    // --- unreadable request bodies -------------------------------------------------------

    private ProblemDetail unreadable(Throwable cause) {
        var ex = new HttpMessageNotReadableException("JSON parse error", cause,
                new MockHttpInputMessage(new byte[0]));
        ResponseEntity<Object> response = handler.handleHttpMessageNotReadable(
                ex, new HttpHeaders(), HttpStatus.BAD_REQUEST, webRequest);
        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        return (ProblemDetail) response.getBody();
    }

    @Test
    void handleHttpMessageNotReadable_namesFieldAndAllowedValuesForUnknownEnumValue() {
        var invalid = InvalidFormatException.from(null, "not one of the values", "DELETED", UserStatus.class);
        invalid.prependPath(new Object(), "status");

        ProblemDetail problem = unreadable(invalid);

        assertThat(problem.getDetail()).isEqualTo("Validation failed");
        assertThat(problem.getProperties())
                .containsEntry("errors", Map.of("status", "must be one of [ACTIVE, BLOCKED]"));
    }

    @Test
    void handleHttpMessageNotReadable_joinsNestedFieldPath() {
        var invalid = InvalidFormatException.from(null, "not one of the values", "DELETED", UserStatus.class);
        invalid.prependPath(new Object(), "status");
        invalid.prependPath(new Object(), "account");

        assertThat(unreadable(invalid).getProperties())
                .containsEntry("errors", Map.of("account.status", "must be one of [ACTIVE, BLOCKED]"));
    }

    @Test
    void handleHttpMessageNotReadable_usesGenericMessageForInvalidNonEnumValue() {
        // e.g. "abc" for a number field: the parser message would leak internal type names
        var invalid = InvalidFormatException.from(null, "not a valid Integer", "abc", Integer.class);

        ProblemDetail problem = unreadable(invalid);

        assertThat(problem.getDetail()).isEqualTo("Malformed request body");
        assertThat(problem.getProperties()).isNull();
    }

    @Test
    void handleHttpMessageNotReadable_usesGenericMessageWhenTargetTypeIsUnknown() {
        var invalid = InvalidFormatException.from(null, "invalid value", "abc", null);

        assertThat(unreadable(invalid).getDetail()).isEqualTo("Malformed request body");
    }

    @Test
    void handleHttpMessageNotReadable_usesGenericMessageForBrokenJson() {
        ProblemDetail problem = unreadable(null);

        assertThat(problem.getDetail()).isEqualTo("Malformed request body");
        assertThat(problem.getInstance()).isEqualTo(URI.create(PATH));
    }

    // --- instance for responses built by the Spring base class ---------------------------

    @Test
    void handleExceptionInternal_addsRequestPathAsInstance() {
        ProblemDetail body = ProblemDetail.forStatus(HttpStatus.METHOD_NOT_ALLOWED);

        handler.handleExceptionInternal(new RuntimeException(), body, new HttpHeaders(),
                HttpStatus.METHOD_NOT_ALLOWED, webRequest);

        assertThat(body.getInstance()).isEqualTo(URI.create(PATH));
    }

    @Test
    void handleExceptionInternal_keepsAnInstanceThatIsAlreadySet() {
        ProblemDetail body = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        body.setInstance(URI.create("/already/set"));

        handler.handleExceptionInternal(new RuntimeException(), body, new HttpHeaders(),
                HttpStatus.BAD_REQUEST, webRequest);

        assertThat(body.getInstance()).isEqualTo(URI.create("/already/set"));
    }

    @Test
    void handleExceptionInternal_skipsInstanceWhenRequestIsNotAServletRequest() {
        ProblemDetail body = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);

        handler.handleExceptionInternal(new RuntimeException(), body, new HttpHeaders(),
                HttpStatus.BAD_REQUEST, mock(WebRequest.class));

        assertThat(body.getInstance()).isNull();
    }

    @Test
    void handleExceptionInternal_leavesOtherBodiesUntouched() {
        ResponseEntity<Object> response = handler.handleExceptionInternal(new RuntimeException(), "plain text",
                new HttpHeaders(), HttpStatus.BAD_REQUEST, webRequest);

        assertThat(response).isNotNull();
        assertThat(response.getBody()).isEqualTo("plain text");
    }
}
