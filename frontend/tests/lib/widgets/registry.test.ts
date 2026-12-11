import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

import {
  BUILT_IN_WIDGET_TYPES,
  type ChartWidgetDefinition,
  type DashboardLayout,
  type KpiWidgetDefinition,
  type PlacedWidget,
  type TableWidgetDefinition,
  type WidgetDefinition,
} from "@/lib/widgets/types";
import {
  DEFAULT_WIDGET_DEFINITIONS,
  WidgetRegistry,
  createWidgetRegistry,
  validateWidgetDefinition,
  widgetRegistry,
  widgetsForPermissions,
} from "@/lib/widgets/registry";
import { ROLE_PERMISSIONS } from "@/shared/permissions/permissions";

// Task C1 (ledger P11, A3 carry-overs M2/M4): pure registry + types, no DOM,
// no components (widget components land in C3). Permission semantics mirror
// hasPerm (src/shared/permissions/platform-roles.ts:19): a "*" entry in the
// user's permission list satisfies every requirement.

function makeDef(overrides: Partial<WidgetDefinition> = {}): WidgetDefinition {
  return {
    id: "test-kpi",
    type: "kpi",
    title: "Test KPI",
    gridConfig: { w: 3, h: 4 },
    dataSource: { kind: "endpoint", endpoint: "/api/v1/reports/overview", params: {} },
    permissions: [],
    config: {},
    ...overrides,
  } as WidgetDefinition;
}

function badDef(patch: Record<string, unknown>): WidgetDefinition {
  return { ...makeDef(), ...patch } as unknown as WidgetDefinition;
}

function makeTableDef(
  pagination: "client" | "server",
  config: TableWidgetDefinition["config"] = {},
): TableWidgetDefinition {
  return {
    id: "test-table",
    type: "table",
    title: "Test Table",
    gridConfig: { w: 12, h: 8 },
    dataSource: { kind: "endpoint", endpoint: "/api/v1/employees", pagination },
    permissions: [],
    config,
  };
}

describe("built-in widget types & default definitions (metadata only, C3 renders)", () => {
  test("BUILT_IN_WIDGET_TYPES lists exactly the 10 brief types in order", () => {
    expect([...BUILT_IN_WIDGET_TYPES]).toEqual([
      "kpi",
      "chart",
      "table",
      "list",
      "calendar",
      "activity-feed",
      "quick-actions",
      "progress-ring",
      "ai-insight",
      "custom",
    ]);
  });

  test("defaults cover each built-in type exactly once, with unique ids", () => {
    expect(DEFAULT_WIDGET_DEFINITIONS.map((d) => d.type).sort()).toEqual(
      [...BUILT_IN_WIDGET_TYPES].sort(),
    );
    const ids = DEFAULT_WIDGET_DEFINITIONS.map((d) => d.id);
    expect(new Set(ids).size).toBe(ids.length);
  });

  test("every default definition passes validation", () => {
    for (const def of DEFAULT_WIDGET_DEFINITIONS) {
      expect(() => validateWidgetDefinition(def)).not.toThrow();
    }
  });

  test("default table definition declares pagination explicitly (M2)", () => {
    const table = DEFAULT_WIDGET_DEFINITIONS.find((d) => d.type === "table")!;
    expect(["endpoint", "none"]).toContain(table.dataSource.kind);
    expect(["client", "server"]).toContain(
      (table.dataSource as { pagination?: string }).pagination ?? "",
    );
  });

  test("singleton widgetRegistry is pre-loaded with the defaults", () => {
    expect(widgetRegistry.list()).toHaveLength(DEFAULT_WIDGET_DEFINITIONS.length);
    expect(widgetRegistry.get("no-such-widget")).toBeUndefined();
  });
});

describe("validateWidgetDefinition — valid definitions pass", () => {
  test("a minimal kpi definition passes", () => {
    expect(() => validateWidgetDefinition(makeDef())).not.toThrow();
  });

  test("grid boundary values w=1/h=1 and w=12 pass", () => {
    expect(() => validateWidgetDefinition(makeDef({ gridConfig: { w: 1, h: 1 } }))).not.toThrow();
    expect(() => validateWidgetDefinition(makeDef({ gridConfig: { w: 12, h: 8 } }))).not.toThrow();
  });

  test("a typed kpi definition with unit/decimals passes (M4 config shape)", () => {
    const def: KpiWidgetDefinition = {
      id: "kpi-headcount",
      type: "kpi",
      title: "Headcount",
      gridConfig: { w: 3, h: 4, minW: 2, minH: 3 },
      dataSource: { kind: "endpoint", endpoint: "/api/v1/reports/overview" },
      permissions: ["employees:read"],
      config: { metricKey: "headcount", unit: "people", decimals: 0, showTrend: true },
      aiInsight: { enabled: false, promptKey: "" },
      export: { pdf: true, excel: false, csv: false },
    };
    expect(() => validateWidgetDefinition(def)).not.toThrow();
  });

  test("a typed chart definition passes (M4 config shape)", () => {
    const def: ChartWidgetDefinition = {
      id: "chart-trend",
      type: "chart",
      title: "Trend",
      gridConfig: { w: 6, h: 8 },
      dataSource: { kind: "endpoint", endpoint: "/api/v1/reports/trend", refreshMs: 300000 },
      permissions: ["reports:read"],
      config: { chartType: "bar", xKey: "month", seriesKeys: ["headcount"] },
    };
    expect(() => validateWidgetDefinition(def)).not.toThrow();
  });
});

describe("validateWidgetDefinition — grid bounds (brief: w 1-12, h>=1)", () => {
  const cases: Array<[string, Record<string, unknown>]> = [
    ["w below 1", { gridConfig: { w: 0, h: 4 } }],
    ["w above 12", { gridConfig: { w: 13, h: 4 } }],
    ["w non-integer", { gridConfig: { w: 2.5, h: 4 } }],
    ["w NaN", { gridConfig: { w: Number.NaN, h: 4 } }],
    ["h below 1", { gridConfig: { w: 3, h: 0 } }],
    ["h negative", { gridConfig: { w: 3, h: -2 } }],
    ["h non-integer", { gridConfig: { w: 3, h: 1.5 } }],
    ["minW below 1", { gridConfig: { w: 3, h: 4, minW: 0 } }],
    ["minW above 12", { gridConfig: { w: 12, h: 4, minW: 13 } }],
    ["minW greater than w", { gridConfig: { w: 3, h: 4, minW: 4 } }],
    ["minH below 1", { gridConfig: { w: 3, h: 4, minH: 0 } }],
    ["minH greater than h", { gridConfig: { w: 3, h: 4, minH: 5 } }],
    ["gridConfig missing", { gridConfig: undefined }],
  ];
  for (const [name, patch] of cases) {
    test(`rejects ${name}`, () => {
      expect(() => validateWidgetDefinition(badDef(patch))).toThrow();
    });
  }
});

describe("validateWidgetDefinition — identity & shape", () => {
  const cases: Array<[string, Record<string, unknown>]> = [
    ["empty id", { id: "" }],
    ["whitespace-only id", { id: "   " }],
    ["empty title", { title: "" }],
    ["whitespace-only title", { title: "  " }],
    ["unknown widget type", { type: "banana" }],
    ["permissions not an array", { permissions: "employees:read" }],
    ["permission entry empty string", { permissions: [""] }],
    ["permission entry non-string", { permissions: [42] }],
    ["dataSource missing", { dataSource: undefined }],
    ["dataSource unknown kind", { dataSource: { kind: "magic" } }],
    ["endpoint kind with empty endpoint", { dataSource: { kind: "endpoint", endpoint: "" } }],
    ["endpoint kind with missing endpoint", { dataSource: { kind: "endpoint" } }],
    ["refreshMs zero", { dataSource: { kind: "endpoint", endpoint: "/x", refreshMs: 0 } }],
    ["refreshMs negative", { dataSource: { kind: "endpoint", endpoint: "/x", refreshMs: -5 } }],
    ["refreshMs NaN", { dataSource: { kind: "endpoint", endpoint: "/x", refreshMs: Number.NaN } }],
    ["params not a record", { dataSource: { kind: "endpoint", endpoint: "/x", params: [] } }],
    ["config null", { config: null }],
    ["config array", { config: [] }],
    ["aiInsight enabled without promptKey", { aiInsight: { enabled: true, promptKey: "" } }],
    ["aiInsight enabled with blank promptKey", { aiInsight: { enabled: true, promptKey: "  " } }],
    ["aiInsight enabled flag non-boolean", { aiInsight: { enabled: "yes", promptKey: "anomaly" } }],
    ["export capability missing csv flag", { export: { pdf: true, excel: true } }],
    ["export capability flag non-boolean", { export: { pdf: "yes", excel: true, csv: true } }],
    ["kpi decimals negative", { type: "kpi", config: { decimals: -1 } }],
    ["kpi decimals non-integer", { type: "kpi", config: { decimals: 1.5 } }],
    ["chartType unknown", { type: "chart", config: { chartType: "scatter" } }],
    ["ai-insight config without promptKey", { type: "ai-insight", config: {} }],
    ["table pageSize zero", { type: "table", config: { pageSize: 0 } }],
  ];
  for (const [name, patch] of cases) {
    test(`rejects ${name}`, () => {
      expect(() => validateWidgetDefinition(badDef(patch))).toThrow();
    });
  }

  test("rejects a null definition outright", () => {
    expect(() => validateWidgetDefinition(null as unknown as WidgetDefinition)).toThrow();
  });
});

describe("M2 — TableWidget pagination must be explicit (A3 server-pagination trap)", () => {
  test("client pagination with client sort/filter flags passes", () => {
    expect(() =>
      validateWidgetDefinition(makeTableDef("client", { clientSortable: true, clientFilterable: true })),
    ).not.toThrow();
  });

  test("server pagination without client flags passes", () => {
    expect(() => validateWidgetDefinition(makeTableDef("server"))).not.toThrow();
    expect(() =>
      validateWidgetDefinition(makeTableDef("server", { clientSortable: false, clientFilterable: false })),
    ).not.toThrow();
  });

  test("server pagination + clientSortable is rejected (no silent sort-on-page)", () => {
    expect(() =>
      validateWidgetDefinition(makeTableDef("server", { clientSortable: true })),
    ).toThrow(/clientSortable|server/i);
  });

  test("server pagination + clientFilterable is rejected (no silent filter-on-page)", () => {
    expect(() =>
      validateWidgetDefinition(makeTableDef("server", { clientFilterable: true })),
    ).toThrow(/clientFilterable|server/i);
  });

  test("endpoint table source without pagination mode is rejected", () => {
    const def = badDef({
      type: "table",
      dataSource: { kind: "endpoint", endpoint: "/api/v1/employees" },
      config: {},
    });
    expect(() => validateWidgetDefinition(def)).toThrow(/pagination/i);
  });

  test("table pagination mode outside client|server is rejected", () => {
    const def = badDef({
      type: "table",
      dataSource: { kind: "endpoint", endpoint: "/api/v1/employees", pagination: "hybrid" },
      config: {},
    });
    expect(() => validateWidgetDefinition(def)).toThrow(/pagination/i);
  });

  test("none-source table without pagination mode is rejected", () => {
    const def = badDef({ type: "table", dataSource: { kind: "none" }, config: {} });
    expect(() => validateWidgetDefinition(def)).toThrow(/pagination/i);
  });
});

describe("custom widget gating — settings:manage required by validator (fix round 1, Important 1)", () => {
  test("custom without settings:manage is rejected (empty and unrelated perms)", () => {
    expect(() =>
      validateWidgetDefinition(badDef({ type: "custom", permissions: [] })),
    ).toThrow(/settings:manage/);
    expect(() =>
      validateWidgetDefinition(badDef({ type: "custom", permissions: ["employees:read"] })),
    ).toThrow(/settings:manage/);
  });

  test("custom carrying settings:manage passes validation", () => {
    expect(() =>
      validateWidgetDefinition(badDef({ type: "custom", permissions: ["settings:manage"] })),
    ).not.toThrow();
    expect(() =>
      validateWidgetDefinition(
        badDef({ type: "custom", permissions: ["settings:manage", "reports:read"] }),
      ),
    ).not.toThrow();
  });

  test("registering a custom definition without settings:manage throws on the registration path", () => {
    const registry = createWidgetRegistry([]);
    expect(() =>
      registry.register(badDef({ id: "custom-open", type: "custom", permissions: [] })),
    ).toThrow(/settings:manage/);
    expect(registry.has("custom-open")).toBe(false);
  });

  test("widgetsForPermissions hides a concrete custom widget from users lacking settings:manage", () => {
    const custom = badDef({ id: "custom-concrete", type: "custom", permissions: ["settings:manage"] });
    expect(widgetsForPermissions([custom], [])).toEqual([]);
    expect(widgetsForPermissions([custom], ["employees:read"])).toEqual([]);
    expect(widgetsForPermissions([custom], ["settings:manage"])).toEqual([custom]);
    expect(widgetsForPermissions([custom], ["*"])).toEqual([custom]);
  });

  test("built-in seed custom definition carries settings:manage and stays valid", () => {
    const seed = DEFAULT_WIDGET_DEFINITIONS.find((d) => d.type === "custom")!;
    expect(seed.permissions).toContain("settings:manage");
    expect(() => validateWidgetDefinition(seed)).not.toThrow();
  });
});

describe("WidgetRegistry — register / get / list", () => {
  test("a fresh empty registry lists nothing and gets nothing", () => {
    const registry = createWidgetRegistry([]);
    expect(registry.list()).toEqual([]);
    expect(registry.get("test-kpi")).toBeUndefined();
    expect(registry.has("test-kpi")).toBe(false);
  });

  test("register stores the definition; get/has find it; register chains", () => {
    const registry = createWidgetRegistry([]);
    const def = makeDef();
    expect(registry.register(def)).toBe(registry);
    expect(registry.get("test-kpi")).toEqual(def);
    expect(registry.has("test-kpi")).toBe(true);
  });

  test("list preserves insertion order and returns a copy", () => {
    const registry = createWidgetRegistry([]);
    registry.register(makeDef({ id: "first" }));
    registry.register(makeDef({ id: "second" }));
    const listed = registry.list();
    expect(listed.map((d) => d.id)).toEqual(["first", "second"]);
    listed.pop();
    expect(registry.list().map((d) => d.id)).toEqual(["first", "second"]);
  });

  test("duplicate id registration throws and leaves the original intact", () => {
    const registry = createWidgetRegistry([]);
    const original = makeDef({ title: "Original" });
    registry.register(original);
    expect(() => registry.register(makeDef({ title: "Impostor" }))).toThrow(/already registered/);
    expect(registry.get("test-kpi")).toEqual(original);
  });

  test("seeding a registry with duplicate ids throws", () => {
    expect(() => new WidgetRegistry([makeDef(), makeDef()])).toThrow(/already registered/);
  });

  test("seeding a registry with an invalid definition throws", () => {
    expect(() => createWidgetRegistry([badDef({ gridConfig: { w: 99, h: 1 } })])).toThrow();
  });

  test("unregister removes a definition exactly once", () => {
    const registry = createWidgetRegistry([makeDef()]);
    expect(registry.unregister("test-kpi")).toBe(true);
    expect(registry.unregister("test-kpi")).toBe(false);
    expect(registry.get("test-kpi")).toBeUndefined();
  });

  test("createWidgetRegistry() with no argument seeds the defaults", () => {
    expect(createWidgetRegistry().list()).toHaveLength(DEFAULT_WIDGET_DEFINITIONS.length);
  });
});

describe("widgetsForPermissions — pure helper mirroring hasPerm", () => {
  const defs: WidgetDefinition[] = [
    makeDef({ id: "public" }),
    makeDef({ id: "employees", permissions: ["employees:read"] }),
    makeDef({ id: "both", permissions: ["employees:read", "reports:read"] }),
    makeDef({ id: "admin", permissions: ["settings:manage"] }),
  ];
  const ids = (list: WidgetDefinition[]) => list.map((d) => d.id);

  test("a definition with no required permissions is visible to everyone", () => {
    expect(ids(widgetsForPermissions(defs, []))).toEqual(["public"]);
    expect(ids(widgetsForPermissions(defs, null))).toEqual(["public"]);
    expect(ids(widgetsForPermissions(defs, undefined))).toEqual(["public"]);
  });

  test("every required permission must be held (AND semantics)", () => {
    expect(ids(widgetsForPermissions(defs, ["employees:read"]))).toEqual(["public", "employees"]);
    expect(ids(widgetsForPermissions(defs, ["employees:read", "reports:read"]))).toEqual([
      "public",
      "employees",
      "both",
    ]);
  });

  test('"*" wildcard satisfies every requirement (hasPerm semantics)', () => {
    expect(ids(widgetsForPermissions(defs, ["*"]))).toEqual(["public", "employees", "both", "admin"]);
    expect(ids(widgetsForPermissions(defs, ROLE_PERMISSIONS.OWNER))).toEqual([
      "public",
      "employees",
      "both",
      "admin",
    ]);
  });

  test("real catalog role: EMPLOYEE sees only the public definition", () => {
    expect(ids(widgetsForPermissions(defs, ROLE_PERMISSIONS.EMPLOYEE))).toEqual(["public"]);
  });

  test("does not mutate its inputs and returns a new array", () => {
    const input = [...defs];
    const perms = ["employees:read"];
    const result = widgetsForPermissions(input, perms);
    expect(result).not.toBe(input);
    expect(input).toEqual(defs);
    expect(perms).toEqual(["employees:read"]);
  });

  test("registry.listForPermissions matches the standalone helper", () => {
    const registry = createWidgetRegistry(defs);
    expect(ids(registry.listForPermissions(["employees:read"]))).toEqual(
      ids(widgetsForPermissions(defs, ["employees:read"])),
    );
  });

  test("default custom widget is permission-gated, others are public", () => {
    const visible = widgetRegistry.listForPermissions([]);
    const visibleIds = visible.map((d) => d.id);
    const custom = DEFAULT_WIDGET_DEFINITIONS.find((d) => d.type === "custom")!;
    expect(visibleIds).not.toContain(custom.id);
    expect(visibleIds).toContain(DEFAULT_WIDGET_DEFINITIONS.find((d) => d.type === "kpi")!.id);
    expect(
      widgetRegistry.listForPermissions(["settings:manage"]).map((d) => d.id),
    ).toContain(custom.id);
  });
});

describe("PlacedWidget / DashboardLayout shapes (consumed by C2/C4)", () => {
  test("a placed widget and a layout carrying it are well-formed", () => {
    const placed: PlacedWidget = { widgetId: "kpi", x: 0, y: 0, w: 3, h: 4 };
    const layout: DashboardLayout = {
      userId: "user-1",
      role: "EMPLOYEE",
      widgets: [placed],
      version: 1,
    };
    expect(layout.widgets[0]).toEqual(placed);
    expect(layout.version).toBe(1);
  });

  test("userId is optional (role-shared layouts)", () => {
    const layout: DashboardLayout = { role: "manager", widgets: [], version: 1 };
    expect(layout.userId).toBeUndefined();
  });
});

describe("type docs encode A3 carry-overs M2/M4", () => {
  // This file lives in frontend/tests/lib/widgets/, so three levels up is frontend/.
  const frontendRoot = join(fileURLToPath(new URL(".", import.meta.url)), "..", "..", "..");
  const typesSource = readFileSync(
    join(frontendRoot, "src", "lib", "widgets", "types.ts"),
    "utf-8",
  );

  test("types.ts carries the M2 pagination contract (client vs server, no sort-on-page)", () => {
    expect(typesSource).toContain("M2");
    expect(typesSource).toMatch(/server/i);
    expect(typesSource).toMatch(/sort-on-page|current page only/i);
  });

  test("types.ts carries the M4 non-finite expectation for KPI/chart configs", () => {
    expect(typesSource).toContain("M4");
    expect(typesSource).toContain("NaN");
    expect(typesSource).toContain("Infinity");
  });
});
