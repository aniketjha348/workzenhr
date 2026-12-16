package com.workzenhr.modules.tenantworkspace.application;

import java.util.List;
import java.util.Map;

/**
 * Navigation catalogue contract for the tenant workspace shell.
 *
 * <p><strong>Client-only surface — no backend route exists in the source.</strong>
 * The TS module {@code src/modules/tenant-workspace} contains no {@code api/}
 * folder and no server service: it is the browser shell
 * ({@code ui/TenantApp.tsx}, command palette, profile menu, brand theme) plus
 * one static catalogue, {@code services/navigation.ts} ({@code NAV}). This
 * interface merely gives that catalogue a Java-backend shape so a future
 * implementation can serve/filter it server-side; it deliberately exposes
 * <em>no</em> {@code @RestController} (see {@code docs/modules/tenant-workspace.md}).
 *
 * <p>Filtering inputs (permissions, tenant feature flags, plan modules) come
 * from the authenticated tenant session owned by the auth module. They are
 * passed in as plain collections here so this module never imports another
 * module. Implementations are pure functions over the static {@code NAV}
 * catalogue ported from {@code navigation.ts}: no persistence, no repository.
 *
 * <p>Two subtly different filtering semantics exist in the source and are
 * preserved as separate methods:
 * <ul>
 *   <li>Sidebar ({@code ui/TenantApp.tsx}): an item is visible when
 *       {@code (!perm || hasPermission) && (!feature || (features[feature] !== false
 *       && planModules.includes(feature)))}; empty groups are dropped.</li>
 *   <li>Command palette ({@code ui/CommandPaletteBody.tsx}): navigation and
 *       quick actions check {@code features[feature] !== false} only — the
 *       plan-module check is missing there. This divergence is a known source
 *       quirk, flagged in the module doc; do not "fix" it silently.</li>
 * </ul>
 */
public interface WorkspaceNavigationService {

    /**
     * Sidebar navigation for the given session capabilities.
     * Mirrors the {@code useMemo} filter in {@code ui/TenantApp.tsx}:
     * permission gate, then feature gate requiring both the tenant feature
     * flag to not be {@code false} and the feature to be in the plan modules;
     * groups with no remaining items are dropped.
     *
     * @param permissions  permission keys held by the current user (never null; may be empty)
     * @param featureFlags tenant feature flags by feature key; a missing key means "not disabled"
     * @param planModules  feature keys included in the tenant's plan
     * @return visible navigation groups in catalogue order
     */
    List<NavGroupResponse> getNavigation(List<String> permissions,
                                         Map<String, Boolean> featureFlags,
                                         List<String> planModules);

    /**
     * Navigation entries as shown in the command palette.
     * Mirrors {@code navItems} in {@code ui/CommandPaletteBody.tsx}: the same
     * catalogue, permission-gated and gated only by
     * {@code featureFlags[feature] !== false} (no plan-module check).
     * The palette flattens the groups and shows each item's group name, so
     * group headings are preserved here.
     *
     * @param permissions  permission keys held by the current user (never null; may be empty)
     * @param featureFlags tenant feature flags by feature key; a missing key means "not disabled"
     * @return visible navigation groups in catalogue order
     */
    List<NavGroupResponse> getPaletteNavigation(List<String> permissions,
                                                Map<String, Boolean> featureFlags);

    /**
     * Command-palette quick actions.
     * Mirrors {@code QUICK_ACTIONS} in {@code ui/CommandPaletteBody.tsx}
     * ("Add employee", "New announcement", "Run payroll", "Add candidate"),
     * filtered by permission and {@code featureFlags[feature] !== false}.
     *
     * @param permissions  permission keys held by the current user (never null; may be empty)
     * @param featureFlags tenant feature flags by feature key; a missing key means "not disabled"
     * @return visible quick actions in catalogue order
     */
    List<NavItemResponse> getQuickActions(List<String> permissions,
                                          Map<String, Boolean> featureFlags);

    /**
     * Default landing route for the workspace root ({@code /app}).
     * Mirrors {@code defaultRouteFor} in {@code ui/TenantApp.tsx}:
     * {@code "employees:read"} holders land on the dashboard, everyone else
     * on their ESS workspace.
     *
     * @param permissions permission keys held by the current user (never null; may be empty)
     * @return {@code "/app/dashboard"} or {@code "/app/ess"}
     */
    String getDefaultRoute(List<String> permissions);
}
