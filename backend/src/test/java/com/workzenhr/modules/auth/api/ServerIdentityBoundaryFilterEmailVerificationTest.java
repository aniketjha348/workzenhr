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
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ServerIdentityBoundaryFilterEmailVerificationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @AfterEach
    void clearHolders() {
        SessionContextHolder.clear();
        TenantContextHolder.clear();
    }

    private static void bindUser(boolean emailVerified, boolean delivered) {
        SessionContextHolder.set(new CurrentUser(
                "u1", "t1", "owner@acme.test", "Owner", "OWNER", "ACTIVE", null,
                false, List.of("*"), SessionScope.TENANT, emailVerified, delivered), "sess-1");
        TenantContextHolder.set(new TenantContext(
                "t1", "acme", "acme.example.com", ZoneId.of("UTC"), "ACTIVE"));
    }

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenant/employees");
        request.setServerName("acme.example.com");
        return request;
    }

    @Test
    void unverifiedOwnerCannotReachTenantDataApis() throws Exception {
        bindUser(false, true);
        AtomicBoolean chainCalled = new AtomicBoolean();

        MockHttpServletResponse response = new MockHttpServletResponse();
        new ServerIdentityBoundaryFilter("admin.example.com")
                .doFilter(request(), response, (FilterChain) (req, res) -> chainCalled.set(true));

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        JsonNode body = MAPPER.readTree(response.getContentAsString());
        assertThat(body.path("errorCode").asText()).isEqualTo("EMAIL_VERIFICATION_REQUIRED");
    }

    @Test
    void unverifiedOwnerWhoseMailFailedCanReachTenantDataApis() throws Exception {
        bindUser(false, false);
        AtomicBoolean chainCalled = new AtomicBoolean();

        MockHttpServletResponse response = new MockHttpServletResponse();
        new ServerIdentityBoundaryFilter("admin.example.com")
                .doFilter(request(), response, (FilterChain) (req, res) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void verifiedOwnerCanReachTenantDataApis() throws Exception {
        bindUser(true, true);
        AtomicBoolean chainCalled = new AtomicBoolean();

        MockHttpServletResponse response = new MockHttpServletResponse();
        new ServerIdentityBoundaryFilter("admin.example.com")
                .doFilter(request(), response, (FilterChain) (req, res) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
