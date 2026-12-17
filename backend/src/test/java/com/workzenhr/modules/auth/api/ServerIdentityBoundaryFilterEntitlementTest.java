package com.workzenhr.modules.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import jakarta.servlet.FilterChain;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ServerIdentityBoundaryFilterEntitlementTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String ATTENDANCE_PATH = "/api/v1/tenant/attendance";

    private TenantEntitlementPort entitlementPort;
    private ServerIdentityBoundaryFilter filter;
    private final AtomicBoolean chainCalled = new AtomicBoolean();

    private final FilterChain recordingChain = (request, response) -> chainCalled.set(true);

    @BeforeEach
    void setUp() {
        entitlementPort = mock(TenantEntitlementPort.class);
        filter = new ServerIdentityBoundaryFilter("admin.example.com", entitlementPort);
        chainCalled.set(false);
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

    private static MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setServerName("acme.example.com");
        return request;
    }

    @Test
    void deniesGatedModuleWhenSubscriptionDoesNotEntitleIt() throws Exception {
        when(entitlementPort.gatedModuleFromPath(ATTENDANCE_PATH)).thenReturn(Optional.of("attendance"));
        when(entitlementPort.isModuleEntitled(eq("t1"), eq("attendance"), any(Instant.class)))
                .thenReturn(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(ATTENDANCE_PATH), response, recordingChain);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        JsonNode body = MAPPER.readTree(response.getContentAsString());
        assertThat(body.path("errorCode").asText()).isEqualTo("MODULE_NOT_ENTITLED");
        verify(entitlementPort).isModuleEntitled(eq("t1"), eq("attendance"), any(Instant.class));
    }

    @Test
    void allowsGatedModuleWhenSubscriptionEntitlesIt() throws Exception {
        when(entitlementPort.gatedModuleFromPath(ATTENDANCE_PATH)).thenReturn(Optional.of("attendance"));
        when(entitlementPort.isModuleEntitled(eq("t1"), eq("attendance"), any(Instant.class)))
                .thenReturn(true);

        filter.doFilter(request(ATTENDANCE_PATH), new MockHttpServletResponse(), recordingChain);

        assertThat(chainCalled).isTrue();
        verify(entitlementPort).isModuleEntitled(eq("t1"), eq("attendance"), any(Instant.class));
    }

    @Test
    void doesNotRunSubscriptionChecksForAlwaysOnModules() throws Exception {
        String path = "/api/v1/tenant/employees";
        when(entitlementPort.gatedModuleFromPath(path)).thenReturn(Optional.empty());

        filter.doFilter(request(path), new MockHttpServletResponse(), recordingChain);

        assertThat(chainCalled).isTrue();
        verify(entitlementPort).gatedModuleFromPath(path);
        verify(entitlementPort, never()).isModuleEntitled(any(), any(), any());
    }
}
