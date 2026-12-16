// Widget registry: pure registration, validation and permission filtering
// for widget definitions (Task C1). No React, no DOM, no I/O — bun-testable
// without a renderer. Widget components land in C3 and register concrete
// definitions (e.g. "kpi-headcount") against this contract.
//
// Permission semantics deliberately mirror the existing catalog model
// (src/shared/permissions/platform-roles.ts hasPerm): the user's granted
// permissions are a flat string[] of catalog keys, "*" satisfies every
// requirement, and a definition renders only when the user holds ALL of
// its required permissions. Enforcement stays server-side; this is the
// same client-side UX gating the navigation already does.

import { hasPerm } from "@/shared/permissions/permissions";

import {
  BUILT_IN_WIDGET_TYPES,
  type ChartType,
  type TablePaginationMode,
  type WidgetDefinition,
  type WidgetType,
} from "./types";

const CHART_TYPES: readonly ChartType[] = ["line", "bar", "area", "pie"];
const TABLE_PAGINATION_MODES: readonly TablePaginationMode[] = ["client", "server"];

/**
 * Catalog key every "custom" (tenant-defined, sandboxed) widget must
 * require. Enforced by the validator for ALL custom registrations — not
 * just the seed default — so a concrete custom widget can never be
 * registered ungated (fix round 1, Important 1). Rejected, not
 * auto-injected: silently rewriting permissions would hide the gate from
 * whoever registers the widget; explicit beats magic.
 */
export const CUSTOM_WIDGET_REQUIRED_PERMISSION = "settings:manage";

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function fail(message: string): never {
  throw new Error(message);
}

function isInteger(value: unknown): value is number {
  return typeof value === "number" && Number.isInteger(value);
}

/**
 * Validate one widget definition, throwing a descriptive Error on the
 * first problem found. Enforces (brief): unique-id is the registry's job,
 * grid bounds w integer 1-12 / h integer >= 1 (minW/minH within those
 * bounds and never larger than w/h), well-formed labeled identity and
 * permission keys, a discriminated data source, and the A3 carry-overs:
 * M2 table sources must declare pagination "client" | "server" and may
 * not combine server pagination with client-side sort/filter (that
 * would silently sort/filter only the current page — see types.ts).
 */
export function validateWidgetDefinition(definition: WidgetDefinition): void {
  if (!isRecord(definition)) {
    fail("Widget definition must be an object");
  }
  const def = definition as unknown as Record<string, unknown>;

  const id = def.id;
  if (typeof id !== "string" || id.trim() === "") {
    fail("Widget definition id must be a non-empty string");
  }
  if (typeof def.title !== "string" || def.title.trim() === "") {
    fail(`Widget "${id}" title must be a non-empty string`);
  }
  const type = def.type;
  if (
    typeof type !== "string" ||
    !(BUILT_IN_WIDGET_TYPES as readonly string[]).includes(type)
  ) {
    fail(
      `Widget "${id}" type must be one of: ${BUILT_IN_WIDGET_TYPES.join(", ")}`,
    );
  }

  if (!isRecord(def.gridConfig)) {
    fail(`Widget "${id}" gridConfig must be an object with w and h`);
  }
  const { w, h, minW, minH } = def.gridConfig;
  if (!isInteger(w) || w < 1 || w > 12) {
    fail(`Widget "${id}" gridConfig.w must be an integer between 1 and 12`);
  }
  if (!isInteger(h) || h < 1) {
    fail(`Widget "${id}" gridConfig.h must be an integer >= 1`);
  }
  if (minW !== undefined && (!isInteger(minW) || minW < 1 || minW > 12 || minW > w)) {
    fail(`Widget "${id}" gridConfig.minW must be an integer between 1 and w`);
  }
  if (minH !== undefined && (!isInteger(minH) || minH < 1 || minH > h)) {
    fail(`Widget "${id}" gridConfig.minH must be an integer between 1 and h`);
  }

  if (
    !Array.isArray(def.permissions) ||
    def.permissions.some((p) => typeof p !== "string" || p.trim() === "")
  ) {
    fail(`Widget "${id}" permissions must be an array of non-empty catalog keys`);
  }

  if (!isRecord(def.dataSource)) {
    fail(`Widget "${id}" dataSource must be an object`);
  }
  const dataSource = def.dataSource;
  if (dataSource.kind !== "endpoint" && dataSource.kind !== "none") {
    fail(`Widget "${id}" dataSource.kind must be "endpoint" or "none"`);
  }
  if (dataSource.kind === "endpoint") {
    if (typeof dataSource.endpoint !== "string" || dataSource.endpoint.trim() === "") {
      fail(`Widget "${id}" dataSource.endpoint must be a non-empty string`);
    }
    if (dataSource.params !== undefined && !isRecord(dataSource.params)) {
      fail(`Widget "${id}" dataSource.params must be a record when present`);
    }
    if (
      dataSource.refreshMs !== undefined &&
      (!isInteger(dataSource.refreshMs) || dataSource.refreshMs < 1)
    ) {
      fail(`Widget "${id}" dataSource.refreshMs must be a positive integer`);
    }
  }

  if (!isRecord(def.config)) {
    fail(`Widget "${id}" config must be an object`);
  }
  const config = def.config;

  if (def.aiInsight !== undefined) {
    if (!isRecord(def.aiInsight) || typeof def.aiInsight.enabled !== "boolean") {
      fail(`Widget "${id}" aiInsight.enabled must be a boolean when aiInsight is present`);
    }
    if (typeof def.aiInsight.promptKey !== "string") {
      fail(`Widget "${id}" aiInsight.promptKey must be a string`);
    }
    if (def.aiInsight.enabled && def.aiInsight.promptKey.trim() === "") {
      fail(`Widget "${id}" aiInsight.promptKey must be non-empty when the insight is enabled`);
    }
  }

  if (def.export !== undefined) {
    if (!isRecord(def.export)) {
      fail(`Widget "${id}" export must be an object of capability flags`);
    }
    for (const flag of ["pdf", "excel", "csv"] as const) {
      if (typeof def.export[flag] !== "boolean") {
        fail(`Widget "${id}" export.${flag} must be a boolean capability flag`);
      }
    }
  }

  // Per-type config checks (only where a bad value breaks rendering).
  if (type === "kpi" || type === "progress-ring") {
    if (
      config.decimals !== undefined &&
      (!isInteger(config.decimals) || config.decimals < 0)
    ) {
      fail(`Widget "${id}" config.decimals must be an integer >= 0`);
    }
  }
  if (type === "chart") {
    if (!(CHART_TYPES as readonly unknown[]).includes(config.chartType)) {
      fail(`Widget "${id}" config.chartType must be one of: ${CHART_TYPES.join(", ")}`);
    }
  }
  if (type === "ai-insight") {
    if (typeof config.promptKey !== "string" || config.promptKey.trim() === "") {
      fail(`Widget "${id}" config.promptKey must be a non-empty string`);
    }
  }
  if (type === "custom") {
    const required = CUSTOM_WIDGET_REQUIRED_PERMISSION;
    if (!(def.permissions as unknown[]).includes(required)) {
      fail(
        `Custom widget "${id}" must carry the "${required}" catalog permission in permissions ` +
          `(tenant-admin gate for sandboxed custom widgets); refusing to register it ungated`,
      );
    }
  }
  if (type === "table" || type === "list") {
    if (config.pageSize !== undefined && (!isInteger(config.pageSize) || config.pageSize < 1)) {
      fail(`Widget "${id}" config.pageSize must be a positive integer`);
    }
  }

  // M2: a table's data source must state its pagination mode explicitly,
  // and server pagination must never be paired with client-side
  // sort/filter over the returned page chunk (sort-on-page trap).
  if (type === "table") {
    const pagination = dataSource.pagination;
    if (!(TABLE_PAGINATION_MODES as readonly unknown[]).includes(pagination)) {
      fail(
        `Table widget "${id}" dataSource.pagination must be explicitly "client" or "server"`,
      );
    }
    for (const flag of ["clientSortable", "clientFilterable"] as const) {
      const value = config[flag];
      if (value !== undefined && typeof value !== "boolean") {
        fail(`Table widget "${id}" config.${flag} must be a boolean when present`);
      }
      if (pagination === "server" && value === true) {
        fail(
          `Table widget "${id}" config.${flag} cannot be true with server pagination: ` +
            `client-side ${flag === "clientSortable" ? "sorting" : "filtering"} would silently ` +
            `apply to the current page only (sort-on-page). Send sort/filter to the server instead.`,
        );
      }
    }
  }
}

/**
 * Pure permission filter: keep the definitions whose required catalog
 * permissions the user fully holds. Mirrors hasPerm exactly — "*" in the
 * user's list satisfies every requirement, null/undefined grants nothing,
 * and a definition with no required permissions is visible to everyone.
 * Returns a new array; inputs are never mutated.
 */
export function widgetsForPermissions(
  definitions: readonly WidgetDefinition[],
  permissions: string[] | undefined | null,
): WidgetDefinition[] {
  return definitions.filter((def) =>
    (def.permissions ?? []).every((required) => hasPerm(permissions, required)),
  );
}

/**
 * Built-in default definitions — one metadata placeholder per type (C1).
 * Concrete widgets (real endpoints, metrics, role layouts) are registered
 * by C3/C4; these defaults exist so the registry is useful immediately and
 * every type is provably registrable/validatable. The custom-widget
 * placeholder is admin-gated via the settings catalog key ("*" or
 * settings:manage holders see it; everyone else does not).
 */
export const DEFAULT_WIDGET_DEFINITIONS: readonly WidgetDefinition[] = [
  {
    id: "kpi",
    type: "kpi",
    title: "KPI",
    gridConfig: { w: 3, h: 4, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: { showTrend: true },
    export: { pdf: true, excel: false, csv: false },
  },
  {
    id: "chart",
    type: "chart",
    title: "Chart",
    gridConfig: { w: 6, h: 8, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: { chartType: "line" },
    export: { pdf: true, excel: true, csv: true },
  },
  {
    id: "table",
    type: "table",
    title: "Table",
    gridConfig: { w: 12, h: 8, minW: 2, minH: 3 },
    // M2: explicit mode. Client = a future concrete definition's source
    // returns the full result set for in-widget paging/sorting/filtering.
    dataSource: { kind: "none", pagination: "client" },
    permissions: [],
    config: { pageSize: 15 },
    export: { pdf: true, excel: true, csv: true },
  },
  {
    id: "list",
    type: "list",
    title: "List",
    gridConfig: { w: 6, h: 8, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: { infiniteScroll: true },
    export: { pdf: false, excel: false, csv: true },
  },
  {
    id: "calendar",
    type: "calendar",
    title: "Calendar",
    gridConfig: { w: 6, h: 8, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: { view: "month" },
    export: { pdf: true, excel: false, csv: false },
  },
  {
    id: "activity-feed",
    type: "activity-feed",
    title: "Activity Feed",
    gridConfig: { w: 4, h: 8, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: {},
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "quick-actions",
    type: "quick-actions",
    title: "Quick Actions",
    gridConfig: { w: 3, h: 4, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: { actions: [] },
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "progress-ring",
    type: "progress-ring",
    title: "Progress",
    gridConfig: { w: 3, h: 4, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: {},
    export: { pdf: true, excel: false, csv: false },
  },
  {
    id: "ai-insight",
    type: "ai-insight",
    title: "AI Insight",
    gridConfig: { w: 12, h: 6, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: [],
    config: { promptKey: "anomaly" },
    aiInsight: { enabled: true, promptKey: "anomaly" },
    export: { pdf: false, excel: false, csv: false },
  },
  {
    id: "custom",
    type: "custom",
    title: "Custom Widget",
    gridConfig: { w: 6, h: 8, minW: 2, minH: 3 },
    dataSource: { kind: "none" },
    permissions: ["settings:manage"],
    config: {},
    export: { pdf: false, excel: false, csv: false },
  },
];

/**
 * An isolated, insertion-ordered registry of widget definitions keyed by
 * id. Registration validates the definition and throws on a duplicate id,
 * leaving any existing entry untouched. Instances are independent — the
 * shared `widgetRegistry` singleton is just the pre-loaded default one.
 */
export class WidgetRegistry {
  private readonly byId = new Map<string, WidgetDefinition>();

  constructor(definitions: readonly WidgetDefinition[] = []) {
    for (const definition of definitions) {
      this.register(definition);
    }
  }

  /** Validate and register a definition. Returns `this` for chaining. */
  register(definition: WidgetDefinition): this {
    validateWidgetDefinition(definition);
    if (this.byId.has(definition.id)) {
      fail(`Widget definition id "${definition.id}" is already registered`);
    }
    this.byId.set(definition.id, definition);
    return this;
  }

  get(id: string): WidgetDefinition | undefined {
    return this.byId.get(id);
  }

  has(id: string): boolean {
    return this.byId.has(id);
  }

  /** Remove a definition; true when one was actually removed. */
  unregister(id: string): boolean {
    return this.byId.delete(id);
  }

  /** All definitions in registration order (a fresh array each call). */
  list(): WidgetDefinition[] {
    return [...this.byId.values()];
  }

  /** Definitions visible to a user holding `permissions` (see helper). */
  listForPermissions(
    permissions: string[] | undefined | null,
  ): WidgetDefinition[] {
    return widgetsForPermissions(this.list(), permissions);
  }
}

/** Create a registry seeded with `definitions` (defaults when omitted). */
export function createWidgetRegistry(
  definitions: readonly WidgetDefinition[] = DEFAULT_WIDGET_DEFINITIONS,
): WidgetRegistry {
  return new WidgetRegistry(definitions);
}

/** The shared, pre-loaded registry C2/C3/C4 register concrete widgets on. */
export const widgetRegistry: WidgetRegistry = createWidgetRegistry();

// Re-exported for callers that only import from the registry module.
export type { WidgetType };
