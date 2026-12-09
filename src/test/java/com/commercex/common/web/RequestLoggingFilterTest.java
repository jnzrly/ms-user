package com.commercex.common.web;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests: the filter runs on mock servlet objects, without Spring MVC.
 */
@ExtendWith(OutputCaptureExtension.class)
class RequestLoggingFilterTest {

    private final RequestLoggingFilter filter = new RequestLoggingFilter();

    private static MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        return request;
    }

    @Test
    void generatesRequestIdWhenHeaderIsMissing() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request("GET", "/api/v1/users"), response, new MockFilterChain());

        String requestId = response.getHeader(RequestLoggingFilter.REQUEST_ID_HEADER);
        assertThat(requestId).isNotNull();
        assertThat(UUID.fromString(requestId)).isNotNull(); // a UUID
    }

    @Test
    void keepsValidRequestIdFromClient() throws Exception {
        MockHttpServletRequest request = request("GET", "/api/v1/users");
        request.addHeader(RequestLoggingFilter.REQUEST_ID_HEADER, "client-id_42");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader(RequestLoggingFilter.REQUEST_ID_HEADER)).isEqualTo("client-id_42");
    }

    @Test
    void replacesUnsafeOrTooLongRequestIds() {
        assertThat(RequestLoggingFilter.resolveRequestId("a".repeat(64))).isEqualTo("a".repeat(64));
        assertThat(RequestLoggingFilter.resolveRequestId("a".repeat(65))).isNotEqualTo("a".repeat(65));
        assertThat(RequestLoggingFilter.resolveRequestId("abc\nFAKE LOG LINE")).doesNotContain("FAKE");
        assertThat(RequestLoggingFilter.resolveRequestId("has space")).isNotEqualTo("has space");
        assertThat(RequestLoggingFilter.resolveRequestId("")).isNotEmpty();
    }

    @Test
    void requestIdIsInMdcDuringTheRequestAndRemovedAfterwards() throws Exception {
        MockHttpServletRequest request = request("GET", "/api/v1/users");
        request.addHeader(RequestLoggingFilter.REQUEST_ID_HEADER, "abc-123");
        AtomicReference<String> seenByChain = new AtomicReference<>();

        filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (req, res) -> seenByChain.set(MDC.get(RequestLoggingFilter.REQUEST_ID_MDC_KEY)));

        assertThat(seenByChain.get()).isEqualTo("abc-123");
        assertThat(MDC.get(RequestLoggingFilter.REQUEST_ID_MDC_KEY)).isNull();
    }

    @Test
    void logsMethodPathStatusButNotTheQueryString(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = request("POST", "/api/v1/users");
        request.setQueryString("email=secret@example.com");

        filter.doFilter(
                request, new MockHttpServletResponse(), (req, res) -> ((HttpServletResponse) res).setStatus(201));

        assertThat(output).contains("POST /api/v1/users -> 201 (");
        // a real duration (end - start), not a clock value: at most a few digits of ms
        assertThat(output).containsPattern("-> 201 \\(\\d{1,5} ms\\)");
        assertThat(output).doesNotContain("secret@example.com");
    }

    @Test
    void logsControlCharactersInThePathAsUnderscores(CapturedOutput output) throws Exception {
        // a line break in the path must not start a forged log line
        MockHttpServletRequest request = request("GET", "/api/v1/users\r\nFAKE -> 200");

        filter.doFilter(
                request, new MockHttpServletResponse(), (req, res) -> ((HttpServletResponse) res).setStatus(404));

        assertThat(output).contains("GET /api/v1/users_FAKE -> 200 -> 404 (");
        assertThat(output).doesNotContain("users\r\nFAKE").doesNotContain("users\nFAKE");
    }

    @Test
    void sanitizeForLog_replacesEachRunOfControlCharactersAndKeepsTheRest() {
        assertThat(RequestLoggingFilter.sanitizeForLog("/a\tb\u0000\u001fc/ü ok"))
                .isEqualTo("/a_b_c/ü ok");
        assertThat(RequestLoggingFilter.sanitizeForLog("/api/v1/users")).isEqualTo("/api/v1/users");
        assertThat(RequestLoggingFilter.sanitizeForLog(null)).isEmpty();
    }

    @Test
    void logsStatus500AndClearsMdcWhenTheChainThrows(CapturedOutput output) {
        MockHttpServletRequest request = request("GET", "/api/v1/users");

        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
                    throw new IllegalStateException("boom");
                }))
                .isInstanceOf(IllegalStateException.class);

        assertThat(output).contains("GET /api/v1/users -> 500 (");
        assertThat(MDC.get(RequestLoggingFilter.REQUEST_ID_MDC_KEY)).isNull();
    }
}
