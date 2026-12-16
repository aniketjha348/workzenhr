package com.workzenhr.modules.tenantworkspace.application;

import java.util.List;

/**
 * A labelled group of navigation destinations.
 *
 * <p>Java port of {@code NavGroup} in
 * {@code src/modules/tenant-workspace/services/navigation.ts}:
 * <pre>{@code
 * export interface NavGroup {
 *   group: string;
 *   items: NavItem[];
 * }
 * }</pre>
 *
 * <p>The source catalogue ({@code NAV}) contains 8 groups / 21 items:
 * Overview, People, Time, Finance, Talent, Workplace, Insights, Configure.
 * Filtering (by permission / feature flag / plan module) happens in
 * {@link WorkspaceNavigationService}; groups left empty by filtering are
 * dropped by the sidebar logic in the source and must likewise be dropped
 * by any implementation.
 *
 * @param group group heading, e.g. "Overview"
 * @param items destinations in display order (defensively copied by implementations)
 */
public record NavGroupResponse(
        String group,
        List<NavItemResponse> items) {
}
