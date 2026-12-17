package com.workzenhr.modules.auth.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.auth.application.PublicEndpointRateLimiter;
import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class PublicEndpointRateLimitFilterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AtomicInteger chainCalls = new AtomicInteger();

    private final FilterChain countingChain = (request, response) -> chainCalls.incrementAndGet();

    private static PublicEndpointRateLimitFilter enabledFilter() {
        return new PublicEndpointRateLimitFilter(provider(new PublicEndpointRateLimiter(true)));
    }

    private static ObjectProvider<PublicEndpointRateLimiter> provider(PublicEndpointRateLimiter limiter) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("limiter", limiter);
        return beans.getBeanProvider(PublicEndpointRateLimiter.class);
    }

    private static MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr("203.0.113.7");
        request.setServerName("demo.example.com");
        return request;
    }

    @Test
    void nonPublicPathsPassThroughUntouched() throws Exception {
        PublicEndpointRateLimitFilter filter = enabledFilter();

        for (int i = 0; i < 20; i++) {
            MockHttpServletRequest request = request("POST", "/api/v1/tenant/demo-request");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, countingChain);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Retry-After")).isNull();
        }
        assertThat(chainCalls.get()).isEqualTo(20);
    }

    @Test
    void prefixLookalikePathIsNotRateLimited() throws Exception {
        PublicEndpointRateLimitFilter filter = enabledFilter();

        for (int i = 0; i < 15; i++) {
            filter.doFilter(request("POST", "/api/v1/publicity/demo-request"),
                    new MockHttpServletResponse(), countingChain);
        }
        assertThat(chainCalls.get()).isEqualTo(15);
    }

    @Test
    void thirtyFirstPostIsRateLimitedWithRetryAfterAndErrorCode() throws Exception {
        PublicEndpointRateLimitFilter filter = enabledFilter();
        String uri = "/api/v1/public/demo-request";

        for (int i = 1; i <= 30; i++) {
            MockHttpServletRequest request = request("POST", uri);
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, countingChain);
            assertThat(response.getStatus()).as("POST %d must pass", i).isEqualTo(200);
        }

        MockHttpServletResponse limited = new MockHttpServletResponse();
        filter.doFilter(request("POST", uri), limited, countingChain);

        assertThat(chainCalls.get()).isEqualTo(30);
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getHeader("Retry-After")).isNotNull();
        assertThat(Long.parseLong(limited.getHeader("Retry-After"))).isPositive();
        assertThat(limited.getContentType()).contains("application/json");

        JsonNode body = MAPPER.readTree(limited.getContentAsString());
        assertThat(body.path("success").asBoolean()).isFalse();
        assertThat(body.path("errorCode").asText()).isEqualTo("RATE_LIMITED");
        assertThat(body.path("error").asText()).isNotBlank();
    }

    @Test
    void getRequestsUseTheWiderGetBudget() throws Exception {
        PublicEndpointRateLimitFilter filter = enabledFilter();
        String uri = "/api/v1/public/careers";

        for (int i = 1; i <= 11; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request("GET", uri), response, countingChain);
            assertThat(response.getStatus()).as("GET %d must pass", i).isEqualTo(200);
            assertThat(response.getHeader("Retry-After")).isNull();
        }
        assertThat(chainCalls.get()).isEqualTo(11);
    }

    @Test
    void postBudgetIsIndependentPerClientIp() throws Exception {
        PublicEndpointRateLimitFilter filter = enabledFilter();
        String uri = "/api/v1/public/demo-request";

        for (int i = 0; i < 30; i++) {
            filter.doFilter(request("POST", uri), new MockHttpServletResponse(), countingChain);
        }
        MockHttpServletResponse limited = new MockHttpServletResponse();
        filter.doFilter(request("POST", uri), limited, countingChain);
        assertThat(limited.getStatus()).isEqualTo(429);

        MockHttpServletRequest otherClient = request("POST", uri);
        otherClient.setRemoteAddr("198.51.100.9");
        MockHttpServletResponse allowed = new MockHttpServletResponse();
        filter.doFilter(otherClient, allowed, countingChain);
        assertThat(allowed.getStatus()).isEqualTo(200);
    }

    @Test
    void spoofedForwardedForDoesNotSelectTheClientKey() throws Exception {
        PublicEndpointRateLimitFilter filter = enabledFilter();
        String uri = "/api/v1/public/demo-request";

        // Budget is spent under the (unspoofable) remoteAddr key, not the
        // attacker-supplied first X-Forwarded-For hop.
        for (int i = 0; i < 30; i++) {
            MockHttpServletRequest request = request("POST", uri);
            request.addHeader("X-Forwarded-For", "1.2.3.4");
            filter.doFilter(request, new MockHttpServletResponse(), countingChain);
        }

        // Rotating X-Forwarded-For from the same remoteAddr must not evade
        // the exhausted budget: same key, so still limited.
        MockHttpServletResponse sameClient = new MockHttpServletResponse();
        MockHttpServletRequest rotated = request("POST", uri);
        rotated.addHeader("X-Forwarded-For", "9.9.9.9");
        filter.doFilter(rotated, sameClient, countingChain);
        assertThat(sameClient.getStatus()).isEqualTo(429);

        // A different remoteAddr presenting the exhausted spoofed
        // X-Forwarded-For shares nothing: the header selects no key.
        MockHttpServletResponse otherClient = new MockHttpServletResponse();
        MockHttpServletRequest forwarded = request("POST", uri);
        forwarded.setRemoteAddr("198.51.100.9");
        forwarded.addHeader("X-Forwarded-For", "1.2.3.4");
        filter.doFilter(forwarded, otherClient, countingChain);
        assertThat(otherClient.getStatus()).isEqualTo(200);
    }

    @Test
    void rotatingHostHeaderDoesNotBypassThePostBudget() throws Exception {
        // Regression: Host is attacker-controlled. Rotating it must not mint a
        // fresh public-surface budget for the same client IP.
        PublicEndpointRateLimitFilter filter = enabledFilter();
        String uri = "/api/v1/public/demo-request";

        for (int i = 0; i < 30; i++) {
            MockHttpServletRequest request = request("POST", uri);
            request.setServerName("host" + i + ".example.com");
            request.addHeader("Host", "host" + i + ".example.com");
            filter.doFilter(request, new MockHttpServletResponse(), countingChain);
        }

        MockHttpServletRequest rotated = request("POST", uri);
        rotated.setServerName("fresh-host.example.com");
        rotated.addHeader("Host", "fresh-host.example.com");
        MockHttpServletResponse limited = new MockHttpServletResponse();
        filter.doFilter(rotated, limited, countingChain);

        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(chainCalls.get()).isEqualTo(30);
    }

    @Test
    void disabledLimiterNeverBlocks() throws Exception {
        PublicEndpointRateLimitFilter filter =
                new PublicEndpointRateLimitFilter(provider(new PublicEndpointRateLimiter(false)));
        String uri = "/api/v1/public/demo-request";

        for (int i = 0; i < 30; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request("POST", uri), response, countingChain);
            assertThat(response.getStatus()).isEqualTo(200);
        }
        assertThat(chainCalls.get()).isEqualTo(30);
    }
}
