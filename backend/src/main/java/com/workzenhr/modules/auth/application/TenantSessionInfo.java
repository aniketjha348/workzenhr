package com.workzenhr.modules.auth.application;

import java.util.List;

/**
 * Everything a tenant session payload needs about the workspace: the
 * {@link TenantInfoResponse} block plus the plan's entitled module keys.
 *
 * <p>Kept as one record so the caller cannot send plan modules without the
 * tenant block (they are resolved together from the same subscription).
 *
 * @param info        workspace block for the session payload
 * @param planModules module keys the tenant's plan entitles (empty when none)
 */
public record TenantSessionInfo(TenantInfoResponse info, List<String> planModules) {

    public TenantSessionInfo {
        planModules = planModules == null ? List.of() : List.copyOf(planModules);
    }
}
