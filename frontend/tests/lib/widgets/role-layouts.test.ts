import { describe, expect, test } from "bun:test";

import {
  ROLE_KEYS,
  USER_ROLE_TO_ROLE_KEY,
  defaultDashboardLayout,
  placedWidgetsForPermissions,
  roleKeyForUserRole,
  roleLayouts,
  validateLayout,
} from "@/lib/widgets/role-layouts";
import { DEFAULT_WIDGET_DEFINITIONS, widgetRegistry } from "@/lib/widgets/registry";
import { DASHBOARD_LAYOUT_VERSION } from "@/components/dashboard/layout-persistence";
import type { PlacedWidget } from "@/lib/widgets/types";

// Task C4 (ruling P11): role default layouts reference ONLY C1-registered
// widget ids, every layout is a valid 12-column placement set (bounds +
// no overlaps + unique ids), session user.role strings (tenant-roles.ts)
// map conservatively to the four dashboard personas with unknown roles
// falling back to the least-privilege employee layout, and the C1
// permission filter drops gated widgets (custom -> settings:manage).

const idsOf = (widgets: readonly PlacedWidget[]): string[] =>
  widgets.map((w) => w.widgetId);

describe("roleLayouts (C4)", () => {
  test("covers exactly the four personas", () => {
    expect([...ROLE_KEYS].sort().join(",")).toBe(
      "employee,executive,manager,tenant-admin",
    );
    expect(Object.keys(roleLayouts).sort().join(",")).toBe(
      [...ROLE_KEYS].sort().join(","),
    );
  });

  test("every layout passes validateLayout and is non-empty", () => {
    for (const key of ROLE_KEYS) {
      expect(roleLayouts[key].length).toBeGreaterThan(0);
      expect(() => validateLayout(roleLayouts[key])).not.toThrow();
    }
  });

  test("every placed widgetId is registered in C1 (and in DEFAULT_WIDGET_DEFINITIONS)", () => {
    const defaultIds = new Set(DEFAULT_WIDGET_DEFINITIONS.map((d) => d.id));
    for (const key of ROLE_KEYS) {
      for (const placed of roleLayouts[key]) {
        expect(widgetRegistry.has(placed.widgetId)).toBe(true);
        expect(defaultIds.has(placed.widgetId)).toBe(true);
      }
    }
  });

  test("widgetIds are unique within each layout (C2 placement identity)", () => {
    for (const key of ROLE_KEYS) {
      const ids = idsOf(roleLayouts[key]);
      expect(new Set(ids).size).toBe(ids.length);
    }
  });

  test("placements respect each definition's minW/minH floors", () => {
    const byId = new Map(DEFAULT_WIDGET_DEFINITIONS.map((d) => [d.id, d]));
    for (const key of ROLE_KEYS) {
      for (const placed of roleLayouts[key]) {
        const def = byId.get(placed.widgetId);
        expect(def).toBeDefined();
        if (!def) continue;
        expect(placed.w).toBeGreaterThanOrEqual(def.gridConfig.minW ?? 1);
        expect(placed.h).toBeGreaterThanOrEqual(def.gridConfig.minH ?? 1);
      }
    }
  });

  test("personas carry their spec-7.1 anchor widgets (and employee stays minimal)", () => {
    expect(idsOf(roleLayouts.executive)).toContain("ai-insight");
    expect(idsOf(roleLayouts.executive)).toContain("kpi");
    expect(idsOf(roleLayouts.manager)).toContain("calendar");
    expect(idsOf(roleLayouts.manager)).toContain("kpi");
    expect(idsOf(roleLayouts.employee)).toContain("quick-actions");
    // Least-privilege employee default: no gated/AI/table surfaces.
    expect(idsOf(roleLayouts.employee)).not.toContain("custom");
    expect(idsOf(roleLayouts.employee)).not.toContain("ai-insight");
    expect(idsOf(roleLayouts.employee)).not.toContain("table");
    expect(idsOf(roleLayouts["tenant-admin"])).toContain("table");
    expect(idsOf(roleLayouts["tenant-admin"])).toContain("custom");
  });

  test("layouts are shelf-packed in reading order (no gaps before later rows)", () => {
    // Every widget (except the first) starts at or after the previous
    // widget's row band edge in reading order — C2 move-left/right relies
    // on same-y neighbours being adjacent in array order.
    for (const key of ROLE_KEYS) {
      const widgets = roleLayouts[key];
      for (let i = 1; i < widgets.length; i += 1) {
        expect(widgets[i].y).toBeGreaterThanOrEqual(widgets[i - 1].y);
      }
    }
  });
});

describe("validateLayout", () => {
  const valid: PlacedWidget[] = [
    { widgetId: "kpi", x: 0, y: 0, w: 3, h: 4 },
    { widgetId: "chart", x: 3, y: 0, w: 6, h: 8 },
  ];

  test("accepts a valid layout and an empty layout", () => {
    expect(() => validateLayout(valid)).not.toThrow();
    expect(() => validateLayout([])).not.toThrow();
  });

  test("rejects overlaps", () => {
    expect(() =>
      validateLayout([
        { widgetId: "kpi", x: 0, y: 0, w: 6, h: 4 },
        { widgetId: "chart", x: 3, y: 2, w: 6, h: 4 },
      ]),
    ).toThrow(/overlap/);
  });

  test("rejects out-of-bounds placements (x + w > 12, negative, zero span)", () => {
    expect(() =>
      validateLayout([{ widgetId: "kpi", x: 10, y: 0, w: 3, h: 4 }]),
    ).toThrow(/12/);
    expect(() =>
      validateLayout([{ widgetId: "kpi", x: -1, y: 0, w: 3, h: 4 }]),
    ).toThrow();
    expect(() =>
      validateLayout([{ widgetId: "kpi", x: 0, y: 0, w: 0, h: 4 }]),
    ).toThrow();
    expect(() =>
      validateLayout([{ widgetId: "kpi", x: 0, y: 0, w: 3, h: 0 }]),
    ).toThrow();
  });

  test("rejects duplicate widgetIds and non-integer coordinates", () => {
    expect(() =>
      validateLayout([
        { widgetId: "kpi", x: 0, y: 0, w: 3, h: 4 },
        { widgetId: "kpi", x: 3, y: 0, w: 3, h: 4 },
      ]),
    ).toThrow(/[Dd]uplicate/);
    expect(() =>
      validateLayout([{ widgetId: "kpi", x: 0.5, y: 0, w: 3, h: 4 }]),
    ).toThrow(/integer/);
  });

  test("rejects empty widgetIds", () => {
    expect(() =>
      validateLayout([{ widgetId: "", x: 0, y: 0, w: 3, h: 4 }]),
    ).toThrow();
    expect(() =>
      validateLayout([{ widgetId: "  ", x: 0, y: 0, w: 3, h: 4 }]),
    ).toThrow();
  });
});

describe("roleKeyForUserRole (session user.role -> persona)", () => {
  test("documented tenant-role mapping table (tenant-roles.ts vocabulary)", () => {
    expect(USER_ROLE_TO_ROLE_KEY).toEqual({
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
  });

  test("maps every tenant role via the derivation helper", () => {
    expect(roleKeyForUserRole("OWNER")).toBe("executive");
    expect(roleKeyForUserRole("HR_ADMIN")).toBe("tenant-admin");
    expect(roleKeyForUserRole("HR_MANAGER")).toBe("manager");
    expect(roleKeyForUserRole("DEPT_MANAGER")).toBe("manager");
    expect(roleKeyForUserRole("TEAM_LEAD")).toBe("manager");
    expect(roleKeyForUserRole("PAYROLL_ADMIN")).toBe("manager");
    expect(roleKeyForUserRole("EMPLOYEE")).toBe("employee");
    expect(roleKeyForUserRole("RECRUITER")).toBe("employee");
    expect(roleKeyForUserRole("CUSTOM")).toBe("employee");
  });

  test("prototype-key role strings fall back to employee (I1: no Object.prototype leakage)", () => {
    for (const hostile of [
      "toString",
      "constructor",
      "hasOwnProperty",
      "valueOf",
      "__proto__",
    ]) {
      expect(roleKeyForUserRole(hostile)).toBe("employee");
    }
    // The full derivation seam must survive hostile input end-to-end.
    const layout = defaultDashboardLayout(roleKeyForUserRole("toString"));
    expect(layout.role).toBe("employee");
    expect(layout.widgets).toEqual(roleLayouts.employee);
  });

  test("mapping record is frozen (no consumer mutation of the persona table)", () => {
    expect(Object.isFrozen(USER_ROLE_TO_ROLE_KEY)).toBe(true);
  });

  test("unknown / platform / missing roles fall back to employee (least privilege, never admin)", () => {
    expect(roleKeyForUserRole("SUPER_ADMIN")).toBe("employee");
    expect(roleKeyForUserRole("OPERATIONS")).toBe("employee");
    expect(roleKeyForUserRole("SUPPORT")).toBe("employee");
    expect(roleKeyForUserRole("WHATEVER")).toBe("employee");
    expect(roleKeyForUserRole("")).toBe("employee");
    expect(roleKeyForUserRole(null)).toBe("employee");
    expect(roleKeyForUserRole(undefined)).toBe("employee");
    // Case-sensitive catalog vocabulary: lowercase lookalikes are unknown.
    expect(roleKeyForUserRole("owner")).toBe("employee");
  });
});

describe("placedWidgetsForPermissions (C1 widgetsForPermissions seam)", () => {
  test("drops the gated custom widget when settings:manage is not held", () => {
    const visible = placedWidgetsForPermissions(roleLayouts["tenant-admin"], []);
    expect(idsOf(visible)).not.toContain("custom");
    // Ungated neighbours survive, order preserved.
    expect(idsOf(visible)).toContain("kpi");
    expect(idsOf(visible)).toContain("table");
    expect(idsOf(visible).indexOf("kpi")).toBeLessThan(
      idsOf(visible).indexOf("table"),
    );
  });

  test("keeps custom for settings:manage holders and for '*'", () => {
    expect(
      idsOf(
        placedWidgetsForPermissions(roleLayouts["tenant-admin"], [
          "settings:manage",
        ]),
      ),
    ).toContain("custom");
    expect(
      idsOf(placedWidgetsForPermissions(roleLayouts["tenant-admin"], ["*"])),
    ).toContain("custom");
  });

  test("employee layout is unchanged for empty grants (all its widgets ungated)", () => {
    expect(
      placedWidgetsForPermissions(roleLayouts.employee, []),
    ).toEqual(roleLayouts.employee);
    expect(
      placedWidgetsForPermissions(roleLayouts.employee, null),
    ).toEqual(roleLayouts.employee);
  });

  test("drops placements whose definition is unknown to the supplied definitions", () => {
    const visible = placedWidgetsForPermissions(
      [
        { widgetId: "kpi", x: 0, y: 0, w: 3, h: 4 },
        { widgetId: "not-registered", x: 3, y: 0, w: 3, h: 4 },
      ],
      ["*"],
    );
    expect(idsOf(visible)).toEqual(["kpi"]);
  });

  test("does not mutate the input placements", () => {
    const input = roleLayouts["tenant-admin"].map((w) => ({ ...w }));
    const before = JSON.stringify(input);
    placedWidgetsForPermissions(input, []);
    expect(JSON.stringify(input)).toBe(before);
  });
});

describe("defaultDashboardLayout (C2 loadLayout fallback seam)", () => {
  test("builds a versioned DashboardLayout keyed by persona role", () => {
    const layout = defaultDashboardLayout("manager");
    expect(layout.role).toBe("manager");
    expect(layout.version).toBe(DASHBOARD_LAYOUT_VERSION);
    expect(layout.widgets).toEqual(roleLayouts.manager);
    expect(layout.userId).toBeUndefined();
  });

  test("invalid (prototype-key) role at runtime falls back to the employee layout instead of throwing", () => {
    const layout = defaultDashboardLayout(
      "toString" as unknown as Parameters<typeof defaultDashboardLayout>[0],
    );
    expect(layout.role).toBe("employee");
    expect(layout.widgets).toEqual(roleLayouts.employee);
  });

  test("returns fresh copies — mutating the result never corrupts roleLayouts", () => {
    const layout = defaultDashboardLayout("executive");
    layout.widgets[0] = { ...layout.widgets[0], x: 5 };
    layout.widgets.push({ widgetId: "kpi", x: 0, y: 99, w: 1, h: 1 });
    expect(roleLayouts.executive[0].x).toBe(0);
    expect(idsOf(roleLayouts.executive)).not.toContain("kpi".repeat(2));
    expect(() => validateLayout(roleLayouts.executive)).not.toThrow();
  });
});
