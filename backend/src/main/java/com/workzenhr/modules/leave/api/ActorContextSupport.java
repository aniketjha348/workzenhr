package com.workzenhr.modules.leave.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Builds {@link LeaveActorContext} purely from server-side state — the
 * authenticated session and the host-resolved tenant context. No request
 * header is ever read (Wave V cleanup of the legacy local-dev fallback): a
 * spoofed {@code X-Tenant-Id}/{@code X-Actor-*}/{@code X-Permissions}/
 * {@code X-Timezone} value cannot influence the context, because the values
 * are never consulted.
 *
 * <p><b>Tenant resolution</b> (highest first):
 * <ol>
 *   <li>{@link TenantContextHolder#get()} — the host-resolved tenant. This is
 *       the server-side boundary (see {@code TenantContext}).</li>
 *   <li>{@link CurrentUserProvider#currentTenantUser()} {@code tenantId} —
 *       the session-bound tenant.</li>
 * </ol>
 * If both are present and differ, resolution fails with
 * {@link BusinessException} ({@link ErrorCodes#FORBIDDEN}, 403): the session
 * must belong to the tenant the host resolved to — this rejects cross-tenant
 * session replay. If neither supplies a tenant, resolution fails closed
 * ({@link ErrorCodes#UNAUTHORIZED}, 401) instead of passing a {@code null}
 * tenant downstream. In production the boundary filter already guarantees a
 * session + host tenant for {@code /api/v1/tenant/**}; this fail-closed guard
 * is defence in depth for any caller that reaches a controller without it.
 *
 * <p><b>Identity fields</b> ({@code actorEmail}/{@code actorRole}/
 * {@code actorUserId}/{@code employeeId}) and <b>permissions</b> come from
 * the session {@link CurrentUser} verbatim (permission list {@code null}
 * becomes empty — "explicitly none").
 *
 * <p><b>Timezone</b>: the holder's zone wins when a tenant context is bound;
 * otherwise the tenant profile's stored timezone; otherwise the Tenant
 * Prisma default ({@code Asia/Kolkata}). The remaining tenant-policy fields
 * ({@code weeklyOffDays}, leave-year type/start month, cross-year flag)
 * come from the {@link TenantProfilePort} tenant row when it supplies them
 * (Wave W); each missing/null field falls back to the Prisma defaults
 * (leaveYearType CALENDAR, startMonth 1, allowCrossYearLeave true,
 * weeklyOffDays empty list normalized in the service). A missing/failing
 * profile port never blocks resolution — defaults apply, never headers.
 */
@Component
public final class ActorContextSupport {

    /** Tenant Prisma default timezone, used when no tenant context is bound. */
    static final String DEFAULT_TIMEZONE = "Asia/Kolkata";

    private final CurrentUserProvider currentUserProvider;
    private final TenantProfilePort tenantProfilePort; // may be null via 1-arg ctor

    @Autowired
    public ActorContextSupport(
            CurrentUserProvider currentUserProvider, TenantProfilePort tenantProfilePort) {
        this.currentUserProvider = currentUserProvider;
        this.tenantProfilePort = tenantProfilePort;
    }

    /** Profile-less variant (policy defaults apply): kept for tests/callers without a port. */
    public ActorContextSupport(CurrentUserProvider currentUserProvider) {
        this(currentUserProvider, null);
    }

    public LeaveActorContext fromSession() {
        Optional<CurrentUser> session = currentTenantUser();
        Optional<TenantContext> holder = TenantContextHolder.get();
        String tenantId = resolveTenantId(session, holder);
        if (tenantId == null) {
            throw new BusinessException(
                    ErrorCodes.UNAUTHORIZED, 401,
                    "No authenticated tenant session for this request.");
        }
        TenantProfile profile = resolveProfile(tenantId);
        String timezone = holder
                .map(context -> context.timezone().toString())
                .orElseGet(() -> profileTimezone(profile));
        return new LeaveActorContext(
                tenantId,
                sessionEmail(session),
                sessionRole(session),
                sessionUserId(session),
                sessionEmployeeId(session),
                resolvePermissions(session),
                profileWeeklyOffDays(profile),
                timezone,
                profileLeaveYearType(profile),
                profileLeaveYearStartMonth(profile),
                profileAllowCrossYear(profile));
    }

    private TenantProfile resolveProfile(String tenantId) {
        if (tenantProfilePort == null || tenantId == null) {
            return null;
        }
        try {
            return tenantProfilePort.findById(tenantId).orElse(null);
        } catch (RuntimeException ex) {
            // A failing profile lookup must never break leave identity
            // resolution: documented Prisma defaults apply instead.
            return null;
        }
    }

    private static String profileTimezone(TenantProfile profile) {
        String timezone = profile == null ? null : nonBlankTrimmed(profile.timezone());
        return timezone == null ? DEFAULT_TIMEZONE : timezone;
    }

    private static List<Integer> profileWeeklyOffDays(TenantProfile profile) {
        if (profile == null || profile.weeklyOffDays() == null) {
            return List.of();
        }
        return new ArrayList<>(profile.weeklyOffDays());
    }

    private static String profileLeaveYearType(TenantProfile profile) {
        String value = profile == null ? null : nonBlankTrimmed(profile.leaveYearType());
        return value == null ? "CALENDAR" : value;
    }

    private static int profileLeaveYearStartMonth(TenantProfile profile) {
        return profile == null || profile.leaveYearStartMonth() == null
                ? 1
                : profile.leaveYearStartMonth();
    }

    private static boolean profileAllowCrossYear(TenantProfile profile) {
        return profile == null || profile.allowCrossYearLeave() == null
                ? true
                : profile.allowCrossYearLeave();
    }

    /**
     * Holder tenant first, then session tenant. Throws FORBIDDEN when both
     * are present and differ; returns {@code null} when neither supplies one.
     */
    private static String resolveTenantId(
            Optional<CurrentUser> session, Optional<TenantContext> holder) {
        String holderTenant = holder
                .map(TenantContext::tenantId)
                .map(ActorContextSupport::nonBlankTrimmed)
                .orElse(null);
        String sessionTenant = session
                .map(CurrentUser::tenantId)
                .map(ActorContextSupport::nonBlankTrimmed)
                .orElse(null);
        if (holderTenant != null && sessionTenant != null && !holderTenant.equals(sessionTenant)) {
            throw new BusinessException(
                    ErrorCodes.FORBIDDEN, 403,
                    "Session tenant does not match the tenant for this host.");
        }
        if (holderTenant != null) {
            return holderTenant;
        }
        return sessionTenant;
    }

    private Optional<CurrentUser> currentTenantUser() {
        if (currentUserProvider == null) {
            return Optional.empty();
        }
        try {
            Optional<CurrentUser> user = currentUserProvider.currentTenantUser();
            return user == null ? Optional.empty() : user;
        } catch (BusinessException ex) {
            // No usable session: treated as anonymous; fromSession() then fails closed.
            return Optional.empty();
        }
    }

    private static List<String> resolvePermissions(Optional<CurrentUser> session) {
        if (session.isPresent() && session.get().permissions() != null) {
            return new ArrayList<>(session.get().permissions());
        }
        return new ArrayList<>();
    }

    private static String sessionUserId(Optional<CurrentUser> session) {
        return session.map(CurrentUser::userId).orElse(null);
    }

    private static String sessionEmail(Optional<CurrentUser> session) {
        return session.map(CurrentUser::email).orElse(null);
    }

    private static String sessionRole(Optional<CurrentUser> session) {
        return session.map(CurrentUser::role).orElse(null);
    }

    private static String sessionEmployeeId(Optional<CurrentUser> session) {
        return session.map(CurrentUser::employeeId).orElse(null);
    }

    private static String nonBlankTrimmed(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
