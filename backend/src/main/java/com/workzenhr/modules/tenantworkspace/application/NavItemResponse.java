package com.workzenhr.modules.tenantworkspace.application;

/**
 * One sidebar / command-palette destination.
 *
 * <p>Java port of the {@code NavItem} contract in
 * {@code src/modules/tenant-workspace/services/navigation.ts} (the only
 * Tier-1 contract this module exports, see its {@code index.ts}):
 * <pre>{@code
 * export interface NavItem {
 *   label: string;
 *   to: string;
 *   icon: typeof Users;
 *   perm?: string;
 *   feature?: string;
 * }
 * }</pre>
 *
 * <p>Mapping notes:
 * <ul>
 *   <li>{@code icon} — in TS this is a Lucide React component reference,
 *       which cannot cross a backend boundary. Here it is the Lucide export
 *       name as a plain string key (e.g. {@code "LayoutDashboard"}); the
 *       frontend maps the key back to its component catalogue.</li>
 *   <li>{@code perm} / {@code feature} — nullable, mirroring the TS optional
 *       fields. {@code perm} is a permission key such as
 *       {@code "employees:read"}; {@code feature} is a plan-feature key such
 *       as {@code "attendance"}.</li>
 *   <li>{@code to} — a client-side route path ({@code /app/...}), not a
 *       backend URL.</li>
 * </ul>
 *
 * <p>The command palette's quick actions
 * ({@code QUICK_ACTIONS} in {@code ui/CommandPaletteBody.tsx}) have exactly
 * this shape ({@code label, to, icon, perm, feature}), so they reuse this
 * record instead of a duplicate type.
 *
 * @param label   display label, e.g. "Employees"
 * @param to      client route path, e.g. "/app/employees"
 * @param icon    Lucide icon key, e.g. "Users" (never null in the source catalogue)
 * @param perm    required permission key, or null when ungated
 * @param feature required feature/plan-module key, or null when ungated
 */
public record NavItemResponse(
        String label,
        String to,
        String icon,
        String perm,
        String feature) {
}
