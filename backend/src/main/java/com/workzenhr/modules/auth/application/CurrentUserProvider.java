package com.workzenhr.modules.auth.application;

import java.util.List;
import java.util.Optional;

/**
 * FOUNDATION CONTRACT — current-user / session resolution for every module.
 *
 * <p>Other modules must obtain the signed-in identity exclusively through
 * this interface (the port of TS {@code getTenantContext} /
 * {@code getPlatformContext} / {@code requireTenantContext} /
 * {@code requirePlatformContext} / {@code requireEmployeeId} in
 * {@code services/session-context.server.ts}). The tenant id always comes
 * from the resolved session — never from a request body, query or header.
 *
 * <p>Semantics carried over from TS (implementation must preserve):
 * <ul>
 *   <li>Only ACTIVE, non-soft-deleted accounts resolve; a tenant login whose
 *       linked employee is EXITED or soft-deleted resolves to nothing.</li>
 *   <li>{@code require*} variants fail with BusinessException when
 *       unauthenticated, when {@code mustChangePassword} is set (except the
 *       password-change path, which uses the plain {@code require*} /
 *       {@code current*} forms), or when the permission / minimum platform
 *       role is not held.</li>
 *   <li>Resolved permissions include {@code "*"} for wildcard holders;
 *       {@link #hasPermission(String)} treats {@code "*"} as holding
 *       everything, as TS does.</li>
 *   <li>Subscription-expiry, tenant-suspension and plan-module gates from TS
 *       {@code requireTenantContext} need billing/tenant data and stay an
 *       implementation TODO (see docs/modules/auth.md) — they are not
 *       expressed on this interface.</li>
 * </ul>
 */
public interface CurrentUserProvider {

    /** The signed-in tenant user of this request/session, if any. */
    Optional<CurrentUser> currentTenantUser();

    /** The signed-in platform user of this request/session, if any. */
    Optional<CurrentUser> currentPlatformUser();

    /** Tenant user or BusinessException (unauthenticated / must-change-password). */
    CurrentUser requireTenantUser();

    /** Tenant user additionally holding {@code permission} (or {@code "*"}). */
    CurrentUser requireTenantUser(String permission);

    /** Platform user or BusinessException (unauthenticated / must-change-password). */
    CurrentUser requirePlatformUser();

    /** Platform user additionally holding at least platform role {@code minRole}. */
    CurrentUser requirePlatformUser(String minRole);

    /** Session-bound tenant id of the current tenant user, if signed in. */
    Optional<String> currentTenantId();

    /** Resolved tenant permissions of the current request (empty when signed out). */
    List<String> currentPermissions();

    /** Whether the current tenant user holds {@code permission} (or {@code "*"}). */
    boolean hasPermission(String permission);

    /**
     * Employee id linked to the current tenant login (ESS endpoints require
     * an employee profile) — BusinessException when none is linked.
     */
    String requireEmployeeId();
}
