// Role default dashboard layouts (Task C4, ruling P11).
//
// Pure data + pure helpers only: no React, no DOM, no I/O. Layouts are
// `PlacedWidget[]` arrays (C1 types) referencing ONLY widget ids
// registered in C1's registry (`DEFAULT_WIDGET_DEFINITIONS` ids == the
// ten built-in type names) — there is exactly one placement per id per
// layout, so personas differ by WHICH widgets they default to and where,
// not by duplicated instances. Concrete definitions (real endpoints,
// metrics) are registered by the page that mounts them (F); registry
// metadata (permissions, grid floors, export flags, table pagination
// mode) governs rendering — see widget-mount.tsx for the mount seam.
//
// Placement model follows C2 (layout-persistence.ts): shelf-packed in
// reading order (array order == visual order, same-y neighbours are
// array neighbours so Move Left/Right work), 12-column bounds, no
// overlaps. `validateLayout` below enforces that contract and runs at
// module load over every shipped layout — an invalid edit fails fast
// at import instead of rendering a broken grid. C1 shipped no layout
// validator (types only) and C2 sanitises on load without rejecting,
// so this helper is C4's strict gate for authored layouts.
//
// Role derivation: session `user.role` is a tenant-role catalog string
// (src/shared/permissions/tenant-roles.ts ROLE_PERMISSIONS keys, carried
// on TenantSessionPayload.user.role). The four dashboard personas are
// NOT a second role model — `roleKeyForUserRole` maps the existing
// vocabulary onto personas (table below), and anything unrecognised —
// including platform roles (SUPER_ADMIN/OPERATIONS/SUPPORT, a different
// authorization domain) and CUSTOM (caller-defined grants) — falls back
// to the least-privilege "employee" layout. Layouts are UX defaults
// only; enforcement stays server-side and `widgetsForPermissions` still
// drops gated placements per-user (see placedWidgetsForPermissions).

import type { DashboardLayout, PlacedWidget, WidgetDefinition } from "./types";
import { DEFAULT_WIDGET_DEFINITIONS, widgetsForPermissions } from "./registry";

/** The four dashboard personas (plan C4 / spec 6.2+7.1 vocabulary). */
export type RoleKey = "executive" | "manager" | "employee" | "tenant-admin";

/** All persona keys, in narrative order. */
export const ROLE_KEYS: readonly RoleKey[] = [
  "executive",
  "manager",
  "employee",
  "tenant-admin",
];

/**
 * Session `user.role` (tenant-roles.ts catalog) -> dashboard persona.
 *
 * Mapping table (documented ruling — conservative, rank-informed):
 * - OWNER        -> executive    (workspace owner / board view)
 * - HR_ADMIN     -> tenant-admin (settings:manage holder; admin surface)
 * - HR_MANAGER   -> manager
 * - DEPT_MANAGER -> manager
 * - TEAM_LEAD    -> manager      (people-lead surface: approvals-adjacent)
 * - PAYROLL_ADMIN-> manager      (functional lead; reports surface)
 * - RECRUITER    -> employee     (functional role, not a people manager)
 * - EMPLOYEE     -> employee
 * - CUSTOM       -> employee     (caller-defined grants; never elevate)
 * Anything else (platform roles, unknown strings, null/undefined)
 * -> employee. The table is deliberately absent-entry = fallback so new
 * roles can never silently inherit a privileged persona.
 */
export const USER_ROLE_TO_ROLE_KEY: Readonly<Record<string, RoleKey>> =
  Object.freeze({
    OWNER: "executive",
    HR_ADMIN: "tenant-admin",
    HR_MANAGER: "manager",
    DEPT_MANAGER: "manager",
    TEAM_LEAD: "manager",
    PAYROLL_ADMIN: "manager",
    RECRUITER: "employee",
    EMPLOYEE: "employee",
    CUSTOM: "employee",
  });

/**
 * Derive the dashboard persona for a session user role string.
 * Unknown/null/undefined -> "employee" (least privilege, never admin).
 */
export function roleKeyForUserRole(
  userRole: string | null | undefined,
): RoleKey {
  if (!userRole) return "employee";
  // hasOwn, NOT `?? "employee"` on a plain-record lookup (fix round 1,
  // I1): prototype keys ("toString", "constructor", "__proto__", …)
  // resolve to inherited Object.prototype members — non-nullish, so a
  // nullish fallback never fires and a function leaks out as a
  // "RoleKey". Own-key check only; everything else -> employee.
  return Object.hasOwn(USER_ROLE_TO_ROLE_KEY, userRole)
    ? USER_ROLE_TO_ROLE_KEY[userRole]
    : "employee";
}

const GRID_COLUMNS = 12;

function fail(message: string): never {
  throw new Error(message);
}

function isInteger(value: unknown): value is number {
  return typeof value === "number" && Number.isInteger(value);
}

/**
 * Strict validation for AUTHORED layouts: throws a descriptive Error on
 * the first problem. Enforces per placement — non-empty unique
 * widgetId, integer coordinates, x/y >= 0, w integer 1-12, h integer
 * >= 1, x + w <= 12 — plus pairwise rectangle non-overlap on the
 * 12-column grid. An empty layout is valid. (C2's load path sanitises
 * user-persisted layouts leniently instead; this gate is for the
 * layouts shipped in code.)
 */
export function validateLayout(widgets: readonly PlacedWidget[]): void {
  if (!Array.isArray(widgets)) {
    fail("Layout widgets must be an array of placed widgets");
  }
  const seen = new Set<string>();
  for (const placed of widgets) {
    if (typeof placed !== "object" || placed === null) {
      fail("Placed widget must be an object");
    }
    const { widgetId, x, y, w, h } = placed;
    if (typeof widgetId !== "string" || widgetId.trim() === "") {
      fail("Placed widget widgetId must be a non-empty string");
    }
    if (seen.has(widgetId)) {
      fail(`Duplicate placed widget "${widgetId}" in layout`);
    }
    seen.add(widgetId);
    if (!isInteger(x) || x < 0) {
      fail(`Widget "${widgetId}" x must be an integer >= 0`);
    }
    if (!isInteger(y) || y < 0) {
      fail(`Widget "${widgetId}" y must be an integer >= 0`);
    }
    if (!isInteger(w) || w < 1 || w > GRID_COLUMNS) {
      fail(`Widget "${widgetId}" w must be an integer between 1 and 12`);
    }
    if (!isInteger(h) || h < 1) {
      fail(`Widget "${widgetId}" h must be an integer >= 1`);
    }
    if (x + w > GRID_COLUMNS) {
      fail(
        `Widget "${widgetId}" runs past the 12-column grid (x + w = ${x + w} > 12)`,
      );
    }
  }
  // Pairwise overlap: rectangles [x, x+w) x [y, y+h) must be disjoint.
  for (let i = 0; i < widgets.length; i += 1) {
    for (let j = i + 1; j < widgets.length; j += 1) {
      const a = widgets[i];
      const b = widgets[j];
      const overlap =
        a.x < b.x + b.w &&
        b.x < a.x + a.w &&
        a.y < b.y + b.h &&
        b.y < a.y + a.h;
      if (overlap) {
        fail(
          `Widgets "${a.widgetId}" and "${b.widgetId}" overlap on the dashboard grid`,
        );
      }
    }
  }
}

/**
 * Default placed widgets per persona. Ids are C1-registered definition
 * ids only (one placement per id); arrangements are shelf-packed in
 * reading order and satisfy each definition's minW/minH floors.
 *
 * - executive: KPI row (kpi / progress-ring / quick-actions /
 *   activity-feed), trend chart + watch list, full-width AI insight
 *   band (spec 7.1 executive row; AI anomaly/forecast/benchmark).
 * - manager: team KPI strip, leave calendar + approvals list, team
 *   table (spec 7.1 manager row).
 * - employee: my-balance KPI + leave progress, quick actions,
 *   calendar (holidays) + list (announcements/payslips). Deliberately
 *   no table / ai-insight / custom surface (least privilege).
 * - tenant-admin: license/utilisation strip, usage chart + health
 *   list, audit table, and the settings:manage-gated custom slot
 *   (dropped per-user by placedWidgetsForPermissions when unheld).
 */
export const roleLayouts: Record<RoleKey, PlacedWidget[]> = {
  executive: [
    { widgetId: "kpi", x: 0, y: 0, w: 3, h: 4 },
    { widgetId: "progress-ring", x: 3, y: 0, w: 3, h: 4 },
    { widgetId: "quick-actions", x: 6, y: 0, w: 3, h: 4 },
    { widgetId: "activity-feed", x: 9, y: 0, w: 3, h: 4 },
    { widgetId: "chart", x: 0, y: 4, w: 6, h: 8 },
    { widgetId: "list", x: 6, y: 4, w: 6, h: 8 },
    { widgetId: "ai-insight", x: 0, y: 12, w: 12, h: 6 },
  ],
  manager: [
    { widgetId: "kpi", x: 0, y: 0, w: 3, h: 4 },
    { widgetId: "quick-actions", x: 3, y: 0, w: 3, h: 4 },
    { widgetId: "progress-ring", x: 6, y: 0, w: 3, h: 4 },
    { widgetId: "activity-feed", x: 9, y: 0, w: 3, h: 4 },
    { widgetId: "calendar", x: 0, y: 4, w: 6, h: 8 },
    { widgetId: "list", x: 6, y: 4, w: 6, h: 8 },
    { widgetId: "table", x: 0, y: 12, w: 12, h: 8 },
  ],
  employee: [
    { widgetId: "kpi", x: 0, y: 0, w: 3, h: 4 },
    { widgetId: "progress-ring", x: 3, y: 0, w: 3, h: 4 },
    { widgetId: "quick-actions", x: 6, y: 0, w: 3, h: 4 },
    { widgetId: "activity-feed", x: 9, y: 0, w: 3, h: 4 },
    { widgetId: "calendar", x: 0, y: 4, w: 6, h: 8 },
    { widgetId: "list", x: 6, y: 4, w: 6, h: 8 },
  ],
  "tenant-admin": [
    { widgetId: "kpi", x: 0, y: 0, w: 3, h: 4 },
    { widgetId: "progress-ring", x: 3, y: 0, w: 3, h: 4 },
    { widgetId: "quick-actions", x: 6, y: 0, w: 3, h: 4 },
    { widgetId: "activity-feed", x: 9, y: 0, w: 3, h: 4 },
    { widgetId: "chart", x: 0, y: 4, w: 6, h: 8 },
    { widgetId: "list", x: 6, y: 4, w: 6, h: 8 },
    { widgetId: "table", x: 0, y: 12, w: 12, h: 8 },
    { widgetId: "custom", x: 0, y: 20, w: 12, h: 6 },
  ],
};

// Fail fast at import: shipped layouts must always satisfy the strict
// gate (also pinned by tests against the C1 registry).
for (const key of ROLE_KEYS) {
  validateLayout(roleLayouts[key]);
  for (const placed of roleLayouts[key]) {
    if (!DEFAULT_WIDGET_DEFINITIONS.some((d) => d.id === placed.widgetId)) {
      fail(
        `Role layout "${key}" references unregistered widget id "${placed.widgetId}"`,
      );
    }
  }
}

/**
 * Permission-filtered view of placed widgets: keeps placements whose
 * definition the user may see under C1's `widgetsForPermissions`
 * (ALL required catalog keys via hasPerm; "*" satisfies all; empty
 * requirements visible to everyone) and drops placements with no
 * matching definition in `definitions` (default: the C1 defaults).
 * Order preserved, inputs never mutated. This is UX gating only —
 * enforcement stays server-side.
 */
export function placedWidgetsForPermissions(
  widgets: readonly PlacedWidget[],
  permissions: string[] | undefined | null,
  definitions: readonly WidgetDefinition[] = DEFAULT_WIDGET_DEFINITIONS,
): PlacedWidget[] {
  const visibleIds = new Set(
    widgetsForPermissions(definitions, permissions).map((d) => d.id),
  );
  return widgets.filter((placed) => visibleIds.has(placed.widgetId));
}

/**
 * Build the persisted-shape `DashboardLayout` for a persona (role =
 * persona key, no userId — role-shared defaults). This is the
 * `fallback` C2's `loadLayout(role, fallback)` expects:
 * `loadLayout(roleKey, defaultDashboardLayout(roleKey))`. Widgets are
 * fresh copies so callers can reorder/persist without corrupting the
 * shared `roleLayouts` constants. `version` must stay in sync with
 * C2's `DASHBOARD_LAYOUT_VERSION` (layout-persistence.ts = 1; pinned by
 * test — kept a literal here so lib/widgets never imports components).
 */
export function defaultDashboardLayout(role: RoleKey): DashboardLayout {
  // Runtime guard (same I1 class): a cast/hostile role string must
  // never index inherited prototype members off the plain record —
  // fall back to the least-privilege employee layout.
  const resolvedRole: RoleKey = Object.hasOwn(roleLayouts, role)
    ? role
    : "employee";
  return {
    role: resolvedRole,
    version: 1,
    widgets: roleLayouts[resolvedRole].map((placed) => ({ ...placed })),
  };
}
