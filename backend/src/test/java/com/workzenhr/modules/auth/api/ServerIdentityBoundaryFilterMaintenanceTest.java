package com.workzenhr.modules.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import jakarta.servlet.FilterChain;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * SEC-02 maintenance gate of {@link ServerIdentityBoundaryFilter}: while the
 * platform maintenance switch is on, tenant APIs answer 503
 * {@code MAINTENANCE_MODE} except for {@code "*"} holders; platform APIs and
 * auth stay reachable; an unavailable settings source fails closed.
 */
class ServerIdentityBoundaryFilterMaintenanceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TENANT_URI = "/api/v1/tenant/attendance";

    private final AtomicBoolean chainCalled = new AtomicBoolean();
    private final FilterChain recordingChain = (request, response) -> chainCalled.set(true);

    private PlatformSettingsPort platformSettings;
    private ServerIdentityBoundaryFilter filter;

    @BeforeEach
    void setUp() {
        platformSettings = mock(PlatformSettingsPort.class);
        filter = new ServerIdentityBoundaryFilter(
                "admin.example.com", (tenantId, path) -> Optional.empty());
        filter.setPlatformSettingsPort(platformSettings);
        chainCalled.set(false);
        TenantContextHolder.set(new TenantContext(
                "t1", "acme", "acme.example.com", ZoneId.of("UTC"), "ACTIVE"));
    }

    @AfterEach
    void clearHolders() {
        SessionContextHolder.clear();
        TenantContextHolder.clear();
    }

    private void session(List<String> permissions, SessionScope scope) {
        SessionContextHolder.set(new CurrentUser(
                "u1", scope == SessionScope.TENANT ? "t1" : null,
                "a@corp.test", "A", "HR_ADMIN", "ACTIVE", null, false,
                permissions, scope), "sess-1");
    }

    private static MockHttpServletRequest tenantRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", TENANT_URI);
        request.setServerName("acme.example.com");
        return request;
    }

    private JsonNode run(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, recordingChain);
        if (response.getContentAsString().isEmpty()) {
            return MAPPER.createObjectNode().put("status", response.getStatus());
        }
        return MAPPER.readTree(response.getContentAsString());
    }

    private static PlatformSettingsData maintenance(boolean enabled, String message) {
        return new PlatformSettingsData(Map.of(), enabled, message);
    }

    @Test
    void maintenanceBlocksTenantApiWithPlatformMessage() throws Exception {
        session(List.of("ess:access"), SessionScope.TENANT);
        when(platformSettings.currentSettings())
                .thenReturn(Optional.of(maintenance(true, "Upgrading the database, back in 30 minutes.")));

        JsonNode body = run(tenantRequest());

        assertThat(chainCalled).isFalse();
        assertThat(body.path("errorCode").asText()).isEqualTo("MAINTENANCE_MODE");
        assertThat(body.path("error").asText())
                .isEqualTo("Upgrading the database, back in 30 minutes.");
    }

    @Test
    void maintenanceWithoutMessageUsesDefaultText() throws Exception {
        session(List.of("ess:access"), SessionScope.TENANT);
        when(platformSettings.currentSettings()).thenReturn(Optional.of(maintenance(true, " ")));

        JsonNode body = run(tenantRequest());

        assertThat(body.path("errorCode").asText()).isEqualTo("MAINTENANCE_MODE");
        assertThat(body.path("error").asText()).contains("temporarily unavailable");
    }

    @Test
    void wildcardHolderBypassesMaintenance() throws Exception {
        session(List.of("*"), SessionScope.TENANT);
        when(platformSettings.currentSettings()).thenReturn(Optional.of(maintenance(true, "down")));

        run(tenantRequest());

        assertThat(chainCalled).isTrue();
    }

    @Test
    void disabledMaintenancePassesThrough() throws Exception {
        session(List.of("ess:access"), SessionScope.TENANT);
        when(platformSettings.currentSettings()).thenReturn(Optional.of(maintenance(false, "down")));

        run(tenantRequest());

        assertThat(chainCalled).isTrue();
    }

    @Test
    void missingSettingsSliceDoesNotBlock() throws Exception {
        session(List.of("ess:access"), SessionScope.TENANT);
        when(platformSettings.currentSettings()).thenReturn(Optional.empty());

        run(tenantRequest());

        assertThat(chainCalled).isTrue();
    }

    @Test
    void unavailableSettingsSourceFailsClosed() throws Exception {
        session(List.of("ess:access"), SessionScope.TENANT);
        when(platformSettings.currentSettings())
                .thenThrow(new IllegalStateException("settings store unavailable"));

        JsonNode body = run(tenantRequest());

        assertThat(chainCalled).isFalse();
        assertThat(body.path("errorCode").asText()).isEqualTo("MAINTENANCE_CHECK_UNAVAILABLE");
    }

    @Test
    void platformApiIsNotMaintenanceGated() throws Exception {
        session(List.of(), SessionScope.PLATFORM);
        when(platformSettings.currentSettings()).thenReturn(Optional.of(maintenance(true, "down")));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/platform/tenants");
        request.setServerName("admin.example.com");

        run(request);

        assertThat(chainCalled).isTrue();
    }
}
