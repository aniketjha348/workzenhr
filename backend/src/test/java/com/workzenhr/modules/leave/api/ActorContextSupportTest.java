package com.workzenhr.modules.leave.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Wave V: the leave context builder reads NO request header any more —
 * identity comes only from the session {@link CurrentUser} and the
 * host-resolved {@link TenantContextHolder}; tenant-policy fields keep the
 * documented Prisma defaults. These tests pin: session identity + holder
 * timezone, holder/session mismatch 403, no-session fail-closed 401, and
 * the policy defaults when present.
 */
class ActorContextSupportTest {

    private final CurrentUserProvider provider = mock(CurrentUserProvider.class);
    private final ActorContextSupport support = new ActorContextSupport(provider);

    @AfterEach
    void clearHolder() {
        TenantContextHolder.clear();
    }

    private static CurrentUser tenantUser(String tenantId, List<String> permissions) {
        return new CurrentUser("u1", tenantId, "a@b.com", "a", "EMPLOYEE", "ACTIVE",
                "e1", false, permissions, SessionScope.TENANT);
    }

    private static TenantContext tenantContext(String tenantId, String zone) {
        return new TenantContext(tenantId, "acme", "acme.example.com",
                ZoneId.of(zone), "ACTIVE");
    }

    private void session(CurrentUser user) {
        when(provider.currentTenantUser()).thenReturn(Optional.ofNullable(user));
    }

    @Test
    void sessionIdentityAndHolderTimezoneResolve() {
        session(tenantUser("t1", List.of("leave:request")));
        TenantContextHolder.set(tenantContext("t1", "Europe/Berlin"));

        LeaveActorContext ctx = support.fromSession();

        assertEquals("t1", ctx.tenantId());
        assertEquals("a@b.com", ctx.actorEmail());
        assertEquals("EMPLOYEE", ctx.actorRole());
        assertEquals("u1", ctx.actorUserId());
        assertEquals("e1", ctx.employeeId());
        assertEquals(List.of("leave:request"), ctx.permissions());
        assertEquals("Europe/Berlin", ctx.timezone());
    }

    @Test
    void policyDefaultsWhenNoHolder() {
        session(tenantUser("t1", List.of()));

        LeaveActorContext ctx = support.fromSession();

        assertEquals("Asia/Kolkata", ctx.timezone());
        assertEquals(List.of(), ctx.weeklyOffDays());
        assertEquals("CALENDAR", ctx.leaveYearType());
        assertEquals(1, ctx.leaveYearStartMonth());
        assertEquals(true, ctx.allowCrossYearLeave());
    }

    @Test
    void holderSessionMismatchFails403() {
        session(tenantUser("t2", List.of("leave:request")));
        TenantContextHolder.set(tenantContext("t1", "Asia/Kolkata"));

        BusinessException ex = assertThrows(BusinessException.class, support::fromSession);

        assertEquals(403, ex.status());
        assertEquals("FORBIDDEN", ex.errorCode());
    }

    @Test
    void noSessionNoHolderFailsClosed401() {
        session(null);

        BusinessException ex = assertThrows(BusinessException.class, support::fromSession);

        assertEquals(401, ex.status());
        assertEquals("UNAUTHORIZED", ex.errorCode());
    }

    @Test
    void nullPermissionsBecomeEmpty() {
        session(tenantUser("t1", null));

        LeaveActorContext ctx = support.fromSession();

        assertEquals(List.of(), ctx.permissions());
    }

    @Test
    void profilePoliciesWinWhenPortSuppliesThem() {
        TenantProfilePort profilePort = mock(TenantProfilePort.class);
        when(profilePort.findById("t1")).thenReturn(Optional.of(new TenantProfile(
                "t1", "Acme", null, null, List.of(0, 6), "America/New_York",
                "FINANCIAL", 4, false)));
        session(tenantUser("t1", List.of("leave:request")));
        ActorContextSupport withProfile = new ActorContextSupport(provider, profilePort);

        LeaveActorContext ctx = withProfile.fromSession();

        assertEquals(List.of(0, 6), ctx.weeklyOffDays());
        assertEquals("America/New_York", ctx.timezone());
        assertEquals("FINANCIAL", ctx.leaveYearType());
        assertEquals(4, ctx.leaveYearStartMonth());
        assertEquals(false, ctx.allowCrossYearLeave());
    }

    @Test
    void holderTimezoneWinsOverProfileTimezone() {
        TenantProfilePort profilePort = mock(TenantProfilePort.class);
        when(profilePort.findById("t1")).thenReturn(Optional.of(new TenantProfile(
                "t1", "Acme", null, null, List.of(0), "America/New_York",
                "CUSTOM", 7, true)));
        session(tenantUser("t1", List.of()));
        TenantContextHolder.set(tenantContext("t1", "Europe/Berlin"));

        LeaveActorContext ctx = new ActorContextSupport(provider, profilePort).fromSession();

        assertEquals("Europe/Berlin", ctx.timezone());
        assertEquals("CUSTOM", ctx.leaveYearType());
        assertEquals(7, ctx.leaveYearStartMonth());
    }

    @Test
    void missingProfileFallsBackToDefaults() {
        TenantProfilePort profilePort = mock(TenantProfilePort.class);
        when(profilePort.findById("t1")).thenReturn(Optional.empty());
        session(tenantUser("t1", List.of()));

        LeaveActorContext ctx = new ActorContextSupport(provider, profilePort).fromSession();

        assertEquals("Asia/Kolkata", ctx.timezone());
        assertEquals("CALENDAR", ctx.leaveYearType());
        assertEquals(1, ctx.leaveYearStartMonth());
        assertEquals(true, ctx.allowCrossYearLeave());
    }
}
