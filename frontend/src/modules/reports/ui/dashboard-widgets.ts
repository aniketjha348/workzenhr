// Concrete dashboard widget catalog for the tenant dashboard (issue #41).
//
// The framework (types, registry, grid, placement, persistence) is reused as
// is; this module only names the real widgets the tenant dashboard mounts and
// the persona defaults for them. Ids keep the framework's built-in type names
// so a placement stays self-describing (widgetId "kpi" = the KPI strip).
//
// Pure data + helpers: no React. The page (DashboardPage) renders each id with
// the existing dashboard section components and owns the queries.

import {
  packPlacedWidgets,
} from "@/components/dashboard/layout-persistence";
import {
  createWidgetRegistry,
} from "@/lib/widgets/registry";
import {
  roleKeyForUserRole,
  placedWidgetsForPermissions,
  type RoleKey,
} from "@/lib/widgets/role-layouts";
import type {
  DashboardLayout,
  PlacedWidget,
  WidgetDefinition,
} from "@/lib/widgets/types";
import { hasPerm } from "@/shared/permissions/permissions";

/**
 * The widgets the tenant dashboard can show, in picker order. Permissions
 * mirror each section's own server-side gate; the grid re-filters them on
 * every load through placedWidgetsForPermissions.
 */
export const DASHBOARD_WIDGET_DEFINITIONS: readonly WidgetDefinition[] = [
  {
    id: "kpi",
    type: "kpi",
    title: "Workforce KPIs",
    gridConfig: { w: 12, h: 2, minW: 4, minH: 2 },
    dataSource: { kind: "none" },
    permissions: ["employees:read"],
    config: { showTrend: true },
    chrome: "bare",
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "chart",
    type: "chart",
    title: "Workforce insights",
    gridConfig: { w: 12, h: 5, minW: 6, minH: 3 },
    dataSource: { kind: "none" },
    permissions: ["employees:read"],
    config: { chartType: "bar" },
    chrome: "bare",
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "table",
    type: "table",
    title: "Pending leave approvals",
    gridConfig: { w: 6, h: 5, minW: 3, minH: 3 },
    dataSource: { kind: "none", pagination: "client" },
    permissions: ["leave:approve"],
    config: { pageSize: 5 },
    chrome: "bare",
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "list",
    type: "list",
    title: "Who's out",
    gridConfig: { w: 6, h: 5, minW: 3, minH: 3 },
    dataSource: { kind: "none" },
    permissions: ["leave:read_all"],
    config: { pageSize: 6 },
    chrome: "bare",
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "activity-feed",
    type: "activity-feed",
    title: "Recent activity",
    gridConfig: { w: 12, h: 5, minW: 6, minH: 3 },
    dataSource: { kind: "none" },
    permissions: ["employees:read"],
    config: {},
    chrome: "bare",
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "calendar",
    type: "calendar",
    title: "Holidays & celebrations",
    gridConfig: { w: 12, h: 4, minW: 3, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: { view: "month" },
    chrome: "bare",
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "quick-actions",
    type: "quick-actions",
    title: "Quick actions",
    gridConfig: { w: 12, h: 2, minW: 3, minH: 2 },
    dataSource: { kind: "none" },
    permissions: [],
    config: {
      actions: [
        { id: "ess", label: "My workspace", href: "/app/ess" },
        { id: "leave", label: "Apply for leave", href: "/app/leave" },
        { id: "notifications", label: "Notifications", href: "/app/notifications" },
      ],
    },
    chrome: "bare",
    export: { pdf: false, excel: false, csv: false },
  },
];

/** Validated registry over the concrete catalog (fails fast at import). */
export const dashboardWidgetRegistry = createWidgetRegistry(DASHBOARD_WIDGET_DEFINITIONS);

export const DASHBOARD_WIDGET_IDS: readonly string[] =
  DASHBOARD_WIDGET_DEFINITIONS.map((definition) => definition.id);

/**
 * Persona defaults, in reading order. Same persona vocabulary as the
 * framework's role layouts (roleKeyForUserRole) - not a second role model.
 */
const PERSONA_WIDGETS: Record<RoleKey, readonly string[]> = {
  executive: ["kpi", "chart", "list", "activity-feed", "calendar", "quick-actions"],
  manager: ["kpi", "table", "list", "activity-feed", "calendar", "quick-actions"],
  employee: ["quick-actions", "calendar", "activity-feed"],
  "tenant-admin": ["kpi", "table", "chart", "list", "activity-feed", "calendar", "quick-actions"],
};

const DEFAULT_SIZE: Record<string, { w: number; h: number }> = Object.fromEntries(
  DASHBOARD_WIDGET_DEFINITIONS.map((definition) => [
    definition.id,
    { w: definition.gridConfig.w, h: definition.gridConfig.h },
  ]),
);

/** Shelf-packed default placements for a persona's allowed widget set. */
export function defaultDashboardWidgets(persona: RoleKey): PlacedWidget[] {
  const ids = PERSONA_WIDGETS[persona] ?? PERSONA_WIDGETS.employee;
  const hasTable = ids.includes("table");
  return packPlacedWidgets(
    ids.map((widgetId) => {
      const base = DEFAULT_SIZE[widgetId] ?? { w: 6, h: 5 };
      // Pair list + table 50/50 when both exist; give list full width when solo.
      const size = widgetId === "list" && !hasTable ? { ...base, w: 12 } : base;
      return {
        widgetId,
        x: 0,
        y: 0,
        ...size,
      };
    }),
  );
}

/**
 * Persistence identity for a signed-in user: persona + user id, so two users
 * with the same role on one device never share a layout (localStorage is the
 * persistence layer the framework ships; there is no server sync endpoint).
 */
export function storageRoleFor(persona: RoleKey, userId: string | null | undefined): string {
  return userId ? `${persona}:${userId}` : persona;
}

/** Persisted-shape layout for `storageRole` seeded from the persona defaults. */
export function defaultDashboardLayoutFor(
  persona: RoleKey,
  storageRole: string,
): DashboardLayout {
  return {
    role: storageRole,
    version: 1,
    widgets: defaultDashboardWidgets(persona),
  };
}

/** Permission-filtered placements for display (order preserved). */
export function visibleDashboardWidgets(
  widgets: readonly PlacedWidget[],
  permissions: readonly string[] | null | undefined,
): PlacedWidget[] {
  return placedWidgetsForPermissions(
    widgets,
    permissions ? [...permissions] : permissions,
    DASHBOARD_WIDGET_DEFINITIONS,
  );
}

/** Persona for the signed-in role string (unknown -> least privilege). */
export function dashboardPersona(role: string | null | undefined): RoleKey {
  return roleKeyForUserRole(role);
}

/** Quick actions rendered by the tenant dashboard quick-actions widget. */
export interface DashboardQuickAction {
  id: "workspace" | "leave" | "notifications";
  label: string;
  to: string;
}

const DASHBOARD_QUICK_ACTIONS: readonly (
  DashboardQuickAction & { perm?: string; feature?: string }
)[] = [
  { id: "workspace", label: "My workspace", to: "/app/ess" },
  {
    id: "leave",
    label: "Apply for leave",
    to: "/app/leave?action=new",
    // Mirrors the sidebar/quick-create gates so a user without leave access
    // never sees a dead shortcut.
    perm: "leave:request",
    feature: "leave",
  },
  { id: "notifications", label: "Notifications", to: "/app/notifications" },
];

/**
 * Permission-, feature- and plan-aware quick actions for the dashboard.
 * "Apply for leave" is dropped when the user lacks leave:request or the leave
 * module is disabled / not in the tenant plan.
 */
export function dashboardQuickActions(
  permissions: readonly string[],
  features: Record<string, boolean> = {},
  planModules: readonly string[] = [],
): DashboardQuickAction[] {
  return DASHBOARD_QUICK_ACTIONS.filter((action) => {
    if (action.perm && !hasPerm([...permissions], action.perm)) return false;
    if (action.feature) {
      if (features[action.feature] === false) return false;
      if (!planModules.includes(action.feature)) return false;
    }
    return true;
  }).map(({ id, label, to }) => ({ id, label, to }));
}
