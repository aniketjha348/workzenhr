package com.workzenhr.platform.tenant.api;

import com.workzenhr.platform.tenant.HttpRequestScope;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TenantNotResolvedException;
import com.workzenhr.platform.tenant.TenantResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TenantResolutionFilterTest {

    private static final TenantContext ACME = new TenantContext(
            "tenant-1", "acme", "acme.example.com", ZoneId.of("Asia/Kolkata"), "ACTIVE");

    private final AtomicBoolean chainCalled = new AtomicBoolean();
    private final AtomicReference<Optional<TenantContext>> seenDuringChain = new AtomicReference<>();

    private final FilterChain recordingChain = (request, response) -> {
        chainCalled.set(true);
        seenDuringChain.set(TenantContextHolder.get());
    };

    @AfterEach
    void clearHolder() {
        TenantContextHolder.clear();
    }

    private MockHttpServletRequest requestFor(String serverName) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName(serverName);
        return request;
    }

    @Test
    void knownHostBindsTenantDuringChainAndClearsAfterwards() throws Exception {
        AtomicReference<String> resolvedHost = new AtomicReference<>();
        TenantResolver resolver = host -> {
            resolvedHost.set(host);
            return ACME;
        };
        TenantResolutionFilter filter = new TenantResolutionFilter(resolver);

        filter.doFilter(requestFor("acme.example.com"), new MockHttpServletResponse(), recordingChain);

        assertEquals("acme.example.com", resolvedHost.get());
        assertTrue(chainCalled.get());
        assertEquals(Optional.of(ACME), seenDuringChain.get());
        assertTrue(TenantContextHolder.get().isEmpty(), "holder must be cleared after the request");
        assertTrue(!HttpRequestScope.isActive(), "request scope must be cleared after the request");
    }

    @Test
    void unknownHostContinuesChainWithoutTenant() throws Exception {
        TenantResolver resolver = host -> {
            throw new TenantNotResolvedException("No tenant resolved for host '" + host + "'");
        };
        TenantResolutionFilter filter = new TenantResolutionFilter(resolver);

        filter.doFilter(requestFor("example.com"), new MockHttpServletResponse(), recordingChain);

        assertTrue(chainCalled.get(), "public/platform hosts must not break");
        assertTrue(seenDuringChain.get().isEmpty());
        assertTrue(TenantContextHolder.get().isEmpty());
    }

    @Test
    void holderClearedEvenWhenChainThrows() {
        TenantResolver resolver = host -> ACME;
        TenantResolutionFilter filter = new TenantResolutionFilter(resolver);
        FilterChain failingChain = (request, response) -> {
            assertEquals(Optional.of(ACME), TenantContextHolder.get());
            throw new ServletException("boom");
        };

        assertThrows(ServletException.class,
                () -> filter.doFilter(requestFor("acme.example.com"),
                        new MockHttpServletResponse(), failingChain));

        assertTrue(TenantContextHolder.get().isEmpty(), "holder must be cleared even on chain exception");
        assertTrue(!HttpRequestScope.isActive(), "request scope must be cleared even on chain exception");
    }
}
