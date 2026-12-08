package com.commercex.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Gives every request an id and writes one log line per request.
 * <ul>
 *   <li><b>Request id:</b> taken from the {@code X-Request-Id} request header when it is a
 *   short, safe token (so a caller can follow one request across services), otherwise a new
 *   UUID. It is returned in the {@code X-Request-Id} response header and put into the MDC as
 *   {@code http.request.id}, so every log line written while the request is handled carries
 *   it (in the ECS log file and on the console).</li>
 *   <li><b>Request log:</b> one {@code INFO} line after the response, e.g.
 *   {@code POST /api/v1/users -> 201 (35 ms)}, with the same values as ECS fields. Only the
 *   method, the path, the status and the duration are logged: no query string, headers or
 *   body, because they can contain personal data.</li>
 * </ul>
 * It runs first, so the id is also set for errors handled later in the chain.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String REQUEST_ID_MDC_KEY = "http.request.id";

    // Letters, digits, '-' and '_' only: a client value is written into logs and headers,
    // so anything else (spaces, line breaks, very long values) is replaced by a new id.
    private static final Pattern VALID_REQUEST_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    // Compiled once: the request log runs on every request
    private static final Pattern CONTROL_CHARACTERS = Pattern.compile("\\p{Cntrl}+");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String requestId = resolveRequestId(request.getHeader(REQUEST_ID_HEADER));
        response.setHeader(REQUEST_ID_HEADER, requestId);
        MDC.put(REQUEST_ID_MDC_KEY, requestId);
        long start = System.nanoTime();
        int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR; // if the chain throws
        try {
            filterChain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            logRequest(request, status, System.nanoTime() - start);
            MDC.remove(REQUEST_ID_MDC_KEY);
        }
    }

    static String resolveRequestId(String headerValue) {
        if (headerValue != null && VALID_REQUEST_ID.matcher(headerValue).matches()) {
            return headerValue;
        }
        return UUID.randomUUID().toString();
    }

    private static void logRequest(HttpServletRequest request, int status, long durationNanos) {
        long durationMillis = TimeUnit.NANOSECONDS.toMillis(durationNanos);
        String method = sanitizeForLog(request.getMethod());
        String path = sanitizeForLog(request.getRequestURI()); // the path without the query string
        log.atInfo()
                .addKeyValue("http.request.method", method)
                .addKeyValue("url.path", path)
                .addKeyValue("http.response.status_code", status)
                .addKeyValue("event.duration", durationNanos) // ECS: nanoseconds
                .log("{} {} -> {} ({} ms)", method, path, status, durationMillis);
    }

    // Method and path come from the client. Control characters (e.g. a line break) could
    // forge extra lines in the plain-text console log, so each run of them becomes one '_'.
    static String sanitizeForLog(String value) {
        return value == null ? "" : CONTROL_CHARACTERS.matcher(value).replaceAll("_");
    }
}
