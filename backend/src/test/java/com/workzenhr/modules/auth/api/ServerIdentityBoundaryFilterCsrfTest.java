package com.workzenhr.modules.auth.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * CSRF boundary of {@link ServerIdentityBoundaryFilter}: a mutation
 * authenticated by the session cookie must echo the CSRF cookie value in
 * {@code X-CSRF-Token}, while header-token transports stay exempt.
 */
class ServerIdentityBoundaryFilterCsrfTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TENANT_URI = "/api/v1/tenant/assets";

    private final AtomicBoolean chainCalled = new AtomicBoolean();
    private final AtomicReference<String> forwardedTenantHeader = new AtomicReference<>();

    private final FilterChain recordingChain = (request, response) -> {
        chainCalled.set(true);
        forwardedTenantHeader.set(((jakarta.servlet.http.HttpServletRequest) request).getHeader("X-Tenant-Id"));
    };

    private ServerIdentityBoundaryFilter filter;

    @BeforeEach
    void setUp() {
        filter = new ServerIdentityBoundaryFilter("admin.example.com");
        chainCalled.set(false);
        forwardedTenantHeader.set(null);
        SessionContextHolder.set(new CurrentUser(
                "u1", "t1", "a@corp.test", "A", "EMPLOYEE", "ACTIVE", null, false,
                List.of("ess:access"), SessionScope.TENANT), "sess-1");
        TenantContextHolder.set(new TenantContext(
                "t1", "acme", "acme.example.com", ZoneId.of("UTC"), "ACTIVE"));
    }

    @AfterEach
    void clearHolders() {
        SessionContextHolder.clear();
        TenantContextHolder.clear();
    }

    private static MockHttpServletRequest cookieRequest(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setServerName("acme.example.com");
        request.setCookies(new Cookie(SessionCookieSupport.NAME, "session-token"),
                new Cookie(CsrfSupport.COOKIE_NAME, "csrf-1"));
        return request;
    }

    @Test
    void cookiePostWithoutCsrfHeaderIsRejected() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(cookieRequest("POST", TENANT_URI), response, recordingChain);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        JsonNode body = MAPPER.readTree(response.getContentAsString());
        assertThat(body.path("success").asBoolean()).isFalse();
        assertThat(body.path("errorCode").asText()).isEqualTo("CSRF_TOKEN_INVALID");
    }

    @Test
    void cookiePostWithMismatchedCsrfHeaderIsRejected() throws Exception {
        MockHttpServletRequest request = cookieRequest("DELETE", TENANT_URI + "/1");
        request.addHeader(CsrfSupport.HEADER_NAME, "csrf-other");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, recordingChain);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(MAPPER.readTree(response.getContentAsString()).path("errorCode").asText())
                .isEqualTo("CSRF_TOKEN_INVALID");
    }

    @Test
    void cookiePostWithMatchingCsrfHeaderPassesThrough() throws Exception {
        MockHttpServletRequest request = cookieRequest("POST", TENANT_URI);
        request.addHeader(CsrfSupport.HEADER_NAME, "csrf-1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, recordingChain);

        assertThat(chainCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(forwardedTenantHeader).hasValue("t1");
    }

    @Test
    void cookieGetIsNotCsrfChecked() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(cookieRequest("GET", TENANT_URI), response, recordingChain);

        assertThat(chainCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void headerTokenTransportIsExemptFromCsrf() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", TENANT_URI);
        request.setServerName("acme.example.com");
        request.setCookies(new Cookie(SessionCookieSupport.NAME, "session-token"));
        request.addHeader(AuthSessionFilter.TOKEN_HEADER, "header-token");

        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertThat(chainCalled).isTrue();
    }


    @Test
    void cookieAuthMutationWithoutCsrfHeaderIsRejected() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(cookieRequest("POST", "/api/v1/auth/logout"), response, recordingChain);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(MAPPER.readTree(response.getContentAsString()).path("errorCode").asText())
                .isEqualTo("CSRF_TOKEN_INVALID");
    }

    @Test
    void cookieAuthMutationWithMatchingCsrfHeaderPasses() throws Exception {
        MockHttpServletRequest request = cookieRequest("POST", "/api/v1/auth/change-password");
        request.addHeader(CsrfSupport.HEADER_NAME, "csrf-1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, recordingChain);

        assertThat(chainCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void cookieLessLoginPostIsNotCsrfChecked() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.setServerName("acme.example.com");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, recordingChain);

        assertThat(chainCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void unauthenticatedPostStillGets401BeforeCsrf() throws Exception {
        SessionContextHolder.clear();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(cookieRequest("POST", TENANT_URI), response, recordingChain);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(MAPPER.readTree(response.getContentAsString()).path("errorCode").asText())
                .isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void featureGatedTenantApiIsRejectedWhenPlanDoesNotIncludeModule() throws Exception {
        filter = new ServerIdentityBoundaryFilter("admin.example.com",
                (tenantId, requestPath) -> java.util.Optional.of(
                        new com.workzenhr.platform.tenant.TenantApiEntitlementPort.Denial(
                                "FEATURE_NOT_ENTITLED", "This module is not included.")));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(cookieRequest("GET", "/api/v1/tenant/payroll/runs"),
                response, recordingChain);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(MAPPER.readTree(response.getContentAsString()).path("errorCode").asText())
                .isEqualTo("FEATURE_NOT_ENTITLED");
    }

    @Test
    void featureGatedTenantApiPassesWhenEntitlementPortAllowsIt() throws Exception {
        filter = new ServerIdentityBoundaryFilter("admin.example.com",
                (tenantId, requestPath) -> java.util.Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(cookieRequest("GET", "/api/v1/tenant/payroll/runs"),
                response, recordingChain);

        assertThat(chainCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void entitlementStorageFailureFailsClosedWithRetryableResponse() throws Exception {
        filter = new ServerIdentityBoundaryFilter("admin.example.com", (tenantId, requestPath) -> {
            throw new IllegalStateException("billing store unavailable");
        });
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(cookieRequest("GET", "/api/v1/tenant/attendance/register"),
                response, recordingChain);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(MAPPER.readTree(response.getContentAsString()).path("errorCode").asText())
                .isEqualTo("ENTITLEMENT_CHECK_UNAVAILABLE");
    }

    @Test
    void encodedTenantUriStillHitsBoundaryViaServletPath() throws Exception {
        // Host resolves tenant t2 while the session belongs to t1: the
        // boundary must reject even when the raw URI is percent-encoded,
        // because classification uses the container-normalized servlet path.
        TenantContextHolder.set(new TenantContext(
                "t2", "beta", "beta.example.com", ZoneId.of("UTC"), "ACTIVE"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/%74enant/assets");
        request.setServerName("beta.example.com");
        request.setServletPath("/api/v1/tenant/assets");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, recordingChain);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(MAPPER.readTree(response.getContentAsString()).path("errorCode").asText())
                .isEqualTo("TENANT_MISMATCH");
    }
}
