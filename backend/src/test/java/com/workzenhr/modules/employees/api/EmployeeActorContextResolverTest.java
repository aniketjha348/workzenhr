package com.workzenhr.modules.employees.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Wave V: the employees resolver reads NO request header any more — identity
 * comes only from the session {@link CurrentUser} and the host-resolved
 * {@link TenantContextHolder}. These tests pin: session identity wins,
 * holder==session resolves, holder/session mismatch fails 403, no session
 * and no holder fails closed 401, and a null permission list becomes empty
 * (never augmented from anywhere).
 */
class EmployeeActorContextResolverTest {

    private final CurrentUserProvider provider = mock(CurrentUserProvider.class);
    private final EmployeeActorContextResolver resolver = new EmployeeActorContextResolver(provider);

    @AfterEach
    void clearHolder() {
        TenantContextHolder.clear();
    }

    private static CurrentUser tenantUser(String tenantId, List<String> permissions) {
        return new CurrentUser("u1", tenantId, "a@b.com", "a", "HR", "ACTIVE",
                "e1", false, permissions, SessionScope.TENANT);
    }

    private static TenantContext tenantContext(String tenantId) {
        return new TenantContext(tenantId, "acme", "acme.example.com",
                ZoneId.of("Asia/Kolkata"), "ACTIVE");
    }

    private void session(CurrentUser user) {
        when(provider.currentTenantUser()).thenReturn(Optional.ofNullable(user));
    }

    @Test
    void sessionIdentityResolvesWithoutHolder() {
        session(tenantUser("t1", List.of("employees:read")));

        EmployeeActorContext ctx = resolver.resolve();

        assertEquals("t1", ctx.tenantId());
        assertEquals("a@b.com", ctx.actorEmail());
        assertEquals("HR", ctx.actorRole());
        assertEquals("u1", ctx.actorUserId());
        assertEquals("e1", ctx.employeeId());
        assertEquals(List.of("employees:read"), ctx.permissions());
    }

    @Test
    void matchingHolderAndSessionResolve() {
        session(tenantUser("t1", List.of("employees:write")));
        TenantContextHolder.set(tenantContext("t1"));

        EmployeeActorContext ctx = resolver.resolve();

        assertEquals("t1", ctx.tenantId());
    }

    @Test
    void holderSessionMismatchFails403() {
        session(tenantUser("t2", List.of("employees:read")));
        TenantContextHolder.set(tenantContext("t1"));

        BusinessException ex = assertThrows(BusinessException.class, resolver::resolve);

        assertEquals(403, ex.status());
        assertEquals("FORBIDDEN", ex.errorCode());
    }

    @Test
    void noSessionNoHolderFailsClosed401() {
        session(null);

        BusinessException ex = assertThrows(BusinessException.class, resolver::resolve);

        assertEquals(401, ex.status());
        assertEquals("UNAUTHORIZED", ex.errorCode());
    }

    @Test
    void providerExceptionIsTreatedAsAnonymousThenFailsClosed() {
        when(provider.currentTenantUser())
                .thenThrow(new BusinessException("UNAUTHORIZED", 401, "no session"));

        BusinessException ex = assertThrows(BusinessException.class, resolver::resolve);

        assertEquals(401, ex.status());
    }

    @Test
    void nullPermissionsBecomeEmpty() {
        session(tenantUser("t1", null));

        EmployeeActorContext ctx = resolver.resolve();

        assertEquals(List.of(), ctx.permissions());
    }
}
