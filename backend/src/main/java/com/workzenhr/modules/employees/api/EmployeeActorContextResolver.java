package com.workzenhr.modules.employees.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Builds the employees {@link EmployeeActorContext} purely from server-side
 * state — the authenticated session and the host-resolved tenant context.
 * No request header is ever read (Wave V cleanup of the legacy local-dev
 * fallback): a spoofed {@code X-Tenant-Id}/{@code X-Actor-*}/{@code
 * X-Permissions} value cannot influence the context, because the values are
 * never consulted.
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
 */
@Component
public final class EmployeeActorContextResolver {

    private final CurrentUserProvider currentUserProvider;

    public EmployeeActorContextResolver(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    public EmployeeActorContext resolve() {
        Optional<CurrentUser> session = currentTenantUser();
        String tenantId = resolveTenantId(session);
        if (tenantId == null) {
            throw new BusinessException(
                    ErrorCodes.UNAUTHORIZED, 401,
                    "No authenticated tenant session for this request.");
        }
        return new EmployeeActorContext(
                tenantId,
                sessionEmail(session),
                sessionRole(session),
                sessionUserId(session),
                sessionEmployeeId(session),
                resolvePermissions(session));
    }

    /**
     * Holder tenant first, then session tenant. Throws FORBIDDEN when both
     * are present and differ; returns {@code null} when neither supplies one.
     */
    private static String resolveTenantId(Optional<CurrentUser> session) {
        String holderTenant = TenantContextHolder.get()
                .map(TenantContext::tenantId)
                .map(EmployeeActorContextResolver::nonBlankTrimmed)
                .orElse(null);
        String sessionTenant = session
                .map(CurrentUser::tenantId)
                .map(EmployeeActorContextResolver::nonBlankTrimmed)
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
            // No usable session: treated as anonymous; resolve() then fails closed.
            return Optional.empty();
        }
    }

    private static List<String> resolvePermissions(Optional<CurrentUser> session) {
        if (session.isPresent() && session.get().permissions() != null) {
            return List.copyOf(session.get().permissions());
        }
        return List.of();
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
