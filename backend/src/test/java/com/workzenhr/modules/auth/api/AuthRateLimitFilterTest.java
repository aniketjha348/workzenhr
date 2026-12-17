package com.workzenhr.modules.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.LoginRateLimiter;
import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthRateLimitFilterTest {

    private static final String LOGIN_URI = "/api/v1/auth/login";
    private static final String EXPECTED_KEY = "203.0.113.7|" + LOGIN_URI;

    private final AtomicInteger chainCalls = new AtomicInteger();
    private final FilterChain countingChain = (request, response) -> chainCalls.incrementAndGet();

    private static MockHttpServletRequest request(String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", LOGIN_URI);
        request.setRemoteAddr("203.0.113.7");
        request.setServerName("demo.example.com");
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }

    private static LoginRateLimiter allowingLimiter() {
        LoginRateLimiter limiter = mock(LoginRateLimiter.class);
        when(limiter.tryAcquire(anyString())).thenReturn(true);
        return limiter;
    }

    @Test
    void spoofedForwardedForDoesNotSelectTheLimiterKey() throws Exception {
        LoginRateLimiter limiter = allowingLimiter();
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);

        filter.doFilter(request("1.2.3.4"), new MockHttpServletResponse(), countingChain);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(limiter, times(1)).tryAcquire(captor.capture());
        assertThat(captor.getValue()).isEqualTo(EXPECTED_KEY);
        assertThat(chainCalls.get()).isEqualTo(1);
    }

    @Test
    void rotatingForwardedForKeepsTheSameLimiterKey() throws Exception {
        LoginRateLimiter limiter = allowingLimiter();
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);

        filter.doFilter(request("1.2.3.4"), new MockHttpServletResponse(), countingChain);
        filter.doFilter(request("9.9.9.9"), new MockHttpServletResponse(), countingChain);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(limiter, times(2)).tryAcquire(captor.capture());
        assertThat(captor.getAllValues()).hasSize(2);
        assertThat(captor.getAllValues().get(1)).isEqualTo(captor.getAllValues().get(0));
        assertThat(captor.getAllValues().get(0)).isEqualTo(EXPECTED_KEY);
    }

    @Test
    void requestWithoutForwardedForUsesRemoteAddr() throws Exception {
        LoginRateLimiter limiter = allowingLimiter();
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);

        filter.doFilter(request(null), new MockHttpServletResponse(), countingChain);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(limiter, times(1)).tryAcquire(captor.capture());
        assertThat(captor.getValue()).isEqualTo(EXPECTED_KEY);
    }

    @Test
    void razorpayOrderCreationIsThrottled() throws Exception {
        LoginRateLimiter limiter = allowingLimiter();
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/api/v1/auth/razorpay-order");
        request.setRemoteAddr("203.0.113.7");
        request.setServerName("demo.example.com");

        filter.doFilter(request, new MockHttpServletResponse(), countingChain);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(limiter, times(1)).tryAcquire(captor.capture());
        assertThat(captor.getValue())
                .isEqualTo("203.0.113.7|/api/v1/auth/razorpay-order");
    }

    @Test
    void blankRemoteAddrFallsBackToUnknownInsteadOfForwardedFor() throws Exception {
        LoginRateLimiter limiter = allowingLimiter();
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);
        MockHttpServletRequest request = request("1.2.3.4");
        request.setRemoteAddr("");

        filter.doFilter(request, new MockHttpServletResponse(), countingChain);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(limiter, times(1)).tryAcquire(captor.capture());
        assertThat(captor.getValue()).isEqualTo("unknown|" + LOGIN_URI);
    }

    @Test
    void passwordResetEndpointsAreThrottled() throws Exception {
        for (String path : new String[]{
                "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password"}) {
            LoginRateLimiter limiter = allowingLimiter();
            AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);
            MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
            request.setRemoteAddr("203.0.113.7");
            request.setServerName("demo.example.com");

            filter.doFilter(request, new MockHttpServletResponse(), countingChain);

            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(limiter, times(1)).tryAcquire(captor.capture());
            assertThat(captor.getValue()).isEqualTo("203.0.113.7|" + path);
        }
    }

    @Test
    void rotatingHostHeaderKeepsTheSameLimiterKey() throws Exception {
        // Regression: Host is attacker-controlled. Rotating it must not mint a
        // fresh per-IP budget on the login throttle.
        LoginRateLimiter limiter = allowingLimiter();
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);

        for (String host : new String[]{"a.example.com", "b.example.com", "workzenhr.in"}) {
            MockHttpServletRequest request = request(null);
            request.setServerName(host);
            request.addHeader("Host", host);
            filter.doFilter(request, new MockHttpServletResponse(), countingChain);
        }

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(limiter, times(3)).tryAcquire(captor.capture());
        assertThat(captor.getAllValues()).containsOnly(EXPECTED_KEY);
    }

    @Test
    void tokenAndSlugOracleEndpointsAreThrottled() throws Exception {
        // Issue #22: verify-email token guessing and the slug/workspace
        // existence oracles get the same IP+host throttle as login.
        for (String path : new String[]{
                "/api/v1/auth/verify-email", "/api/v1/auth/slug-check"}) {
            LoginRateLimiter limiter = allowingLimiter();
            AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);
            MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
            request.setRemoteAddr("203.0.113.7");
            request.setServerName("demo.example.com");

            filter.doFilter(request, new MockHttpServletResponse(), countingChain);

            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(limiter, times(1)).tryAcquire(captor.capture());
            assertThat(captor.getValue()).isEqualTo("203.0.113.7|" + path);
        }
    }

    @Test
    void workspaceLookupIsThrottledOnGetOnly() throws Exception {
        LoginRateLimiter limiter = allowingLimiter();
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);
        MockHttpServletRequest get = new MockHttpServletRequest("GET", "/api/v1/auth/workspace");
        get.setRemoteAddr("203.0.113.7");
        get.setServerName("demo.example.com");

        filter.doFilter(get, new MockHttpServletResponse(), countingChain);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(limiter, times(1)).tryAcquire(captor.capture());
        assertThat(captor.getValue()).isEqualTo("203.0.113.7|/api/v1/auth/workspace");

        // Method mismatch: a GET on a POST-only limited path stays unthrottled.
        LoginRateLimiter second = allowingLimiter();
        AuthRateLimitFilter filter2 = new AuthRateLimitFilter(second);
        MockHttpServletRequest loginGet = new MockHttpServletRequest("GET", LOGIN_URI);
        loginGet.setRemoteAddr("203.0.113.7");
        loginGet.setServerName("demo.example.com");
        filter2.doFilter(loginGet, new MockHttpServletResponse(), countingChain);
        verify(second, times(0)).tryAcquire(anyString());
    }
}
