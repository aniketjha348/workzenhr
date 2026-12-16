package com.workzenhr.platform.infrastructure.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** X-Request-Id propagation, MDC lifecycle and untrusted-header rejection. */
class RequestCorrelationFilterTest {

    private final RequestCorrelationFilter filter = new RequestCorrelationFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private MockHttpServletResponse run(String incomingHeader, AtomicReference<String> seenInChain)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenant/employees");
        if (incomingHeader != null) {
            request.addHeader(RequestCorrelationFilter.HEADER, incomingHeader);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            seenInChain.set(MDC.get(RequestCorrelationFilter.MDC_KEY));
        };
        filter.doFilter(request, response, chain);
        return response;
    }

    @Test
    void propagatesASafeCallerRequestIdAndClearsMdc() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();

        MockHttpServletResponse response = run("req-123.alpha_1", seen);

        assertEquals("req-123.alpha_1", response.getHeader(RequestCorrelationFilter.HEADER));
        assertEquals("req-123.alpha_1", seen.get());
        assertNull(MDC.get(RequestCorrelationFilter.MDC_KEY), "MDC must be cleared after the request");
    }

    @Test
    void generatesAUuidWhenTheHeaderIsMissingOrUnsafe() throws Exception {
        AtomicReference<String> seenMissing = new AtomicReference<>();
        MockHttpServletResponse missing = run(null, seenMissing);

        assertNotNull(missing.getHeader(RequestCorrelationFilter.HEADER));
        assertTrue(missing.getHeader(RequestCorrelationFilter.HEADER)
                .matches("[0-9a-f-]{36}"));
        assertEquals(missing.getHeader(RequestCorrelationFilter.HEADER), seenMissing.get());

        AtomicReference<String> seenInjected = new AtomicReference<>();
        MockHttpServletResponse injected = run("bad id\r\nX-Injected: 1", seenInjected);

        assertTrue(injected.getHeader(RequestCorrelationFilter.HEADER).matches("[0-9a-f-]{36}"));
        assertTrue(!seenInjected.get().contains("\r"));
        assertNull(MDC.get(RequestCorrelationFilter.MDC_KEY));
    }

    @Test
    void mdcIsClearedEvenWhenTheChainThrows() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/boom");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain failing = (req, res) -> {
            throw new IllegalStateException("downstream failure");
        };

        try {
            filter.doFilter(request, response, failing);
        } catch (Exception expected) {
            // expected
        }

        assertNull(MDC.get(RequestCorrelationFilter.MDC_KEY));
    }
}
