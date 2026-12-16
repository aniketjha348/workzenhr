package com.workzenhr.modules.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.HttpRequestScope;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TrustedUnscopedRequest;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Pins the binding resolution of {@link TenantScopedTransactionManager}:
 * server-derived session first, host context second, platform default last —
 * and a TENANT session without a tenant id fails closed.
 */
class TenantScopedTransactionManagerTest {

    @AfterEach
    void clearHolders() {
        SessionContextHolder.clear();
        TenantContextHolder.clear();
        TrustedUnscopedRequest.exit();
        HttpRequestScope.exit();
        RequestContextHolder.resetRequestAttributes();
    }

    private static CurrentUser tenantUser(String tenantId) {
        return new CurrentUser("user-1", tenantId, "owner@example.com", "Owner", "OWNER",
                "ACTIVE", null, false, List.of("*"), SessionScope.TENANT);
    }

    private static CurrentUser platformUser() {
        return new CurrentUser("platform-1", null, "ops@example.com", "Ops", "PLATFORM_ADMIN",
                "ACTIVE", null, false, List.of(), SessionScope.PLATFORM);
    }

    private static TenantContext hostTenant(String tenantId) {
        return new TenantContext(tenantId, "acme", "acme.example.com", ZoneId.of("Asia/Kolkata"), "ACTIVE");
    }

    @Test
    void tenantSessionBindsAppRoleWithSessionTenant() {
        SessionContextHolder.set(tenantUser("tenant-a"), "session-1");

        TenantScopedTransactionManager.Binding binding = TenantScopedTransactionManager.resolveBinding();

        assertThat(binding.scope()).isEqualTo("tenant");
        assertThat(binding.tenantId()).isEqualTo("tenant-a");
        assertThat(binding.roleName()).isEqualTo("workzenhr_app");
    }

    @Test
    void platformSessionBindsPlatformScopeWithoutRoleSwitch() {
        SessionContextHolder.set(platformUser(), "session-2");

        TenantScopedTransactionManager.Binding binding = TenantScopedTransactionManager.resolveBinding();

        assertThat(binding.scope()).isEqualTo("platform");
        assertThat(binding.tenantId()).isNull();
        // Platform scope keeps the connection role (owner): the RLS-bound app
        // role must never see platform-wide data, and workzenhr_platform has
        // no BYPASSRLS on managed PostgreSQL.
        assertThat(binding.roleName()).isNull();
    }

    @Test
    void hostContextBindsTenantWhenNoSession() {
        TenantContextHolder.set(hostTenant("tenant-b"));

        TenantScopedTransactionManager.Binding binding = TenantScopedTransactionManager.resolveBinding();

        assertThat(binding.scope()).isEqualTo("tenant");
        assertThat(binding.tenantId()).isEqualTo("tenant-b");
        assertThat(binding.roleName()).isEqualTo("workzenhr_app");
    }

    @Test
    void nothingBoundDefaultsToPlatformScope() {
        TenantScopedTransactionManager.Binding binding = TenantScopedTransactionManager.resolveBinding();

        assertThat(binding.scope()).isEqualTo("platform");
        assertThat(binding.roleName()).isNull();
    }

    @Test
    void httpRequestWithoutContextFailsClosedInsteadOfPlatformBypass() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest("GET", "/api/v1/tenant/employees")));
        HttpRequestScope.enter();

        assertThatThrownBy(TenantScopedTransactionManager::resolveBinding)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unscoped HTTP transaction");
    }

    @Test
    void springTestRequestAttributesWithoutHttpScopeKeepPlatformFallback() {
        // Spring's integration-test framework binds mock request attributes
        // around test methods even when calling services directly (no HTTP).
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest("GET", "/api/v1/tenant/employees")));

        TenantScopedTransactionManager.Binding binding = TenantScopedTransactionManager.resolveBinding();

        assertThat(binding.scope()).isEqualTo("platform");
    }

    @Test
    void trustedDeferredResolutionRequestKeepsPlatformScopeUntilBinderRuns() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest("POST", "/api/v1/public/offers/o1")));
        HttpRequestScope.enter();
        TrustedUnscopedRequest.enter();

        TenantScopedTransactionManager.Binding binding = TenantScopedTransactionManager.resolveBinding();

        assertThat(binding.scope()).isEqualTo("platform");
        assertThat(binding.roleName()).isNull();
    }

    @Test
    void tenantSessionWithoutTenantIdFailsClosed() {
        SessionContextHolder.set(tenantUser(null), "session-3");

        assertThatThrownBy(TenantScopedTransactionManager::resolveBinding)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TENANT session without a tenant id");
    }
}
