// Widget framework type system (Task C1, spec Section 6.2).
//
// Pure types + metadata constants only: no React, no DOM, no fetching.
// Widget *components* land in C3; this module is the contract they, the
// dashboard grid (C2), role layouts (C4), AI insights (D4) and export (E3)
// are built against. `registry.ts` holds the runtime registry + validation.
//
// Rulings baked in here (brief / ledger):
// - Ten built-in widget types (brief), not the six sketched in spec 6.2.
// - `aiInsight.promptKey` names a D2 prompt template; it is metadata only
//   until D4 renders it (spec 6.2 sketched an inline `prompt` string).
// - `export` carries capability flags only; E3 implements the downloads.
// - `dataSource` is an explicit discriminated union (`kind`), so a widget
//   never invents a fake endpoint to satisfy the type: presentational
//   widgets say `{ kind: "none" }`.
// - Permission strings are catalog keys from
//   src/shared/permissions/permission-catalog.ts — no second model.

/** The ten built-in widget types registered as metadata in C1. */
export const BUILT_IN_WIDGET_TYPES = [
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
] as const;

/** A built-in widget type. Tenant-defined widgets use the "custom" type. */
export type WidgetType = (typeof BUILT_IN_WIDGET_TYPES)[number];

/**
 * Grid footprint defaults for a definition, on the 12-column dashboard
 * grid (C2). `w` is columns: integer 1-12. `h` is rows: integer >= 1
 * (brief bound; C2 may impose a larger placement minimum). Optional
 * `minW`/`minH` are resize floors and must not exceed `w`/`h`.
 */
export interface WidgetGridConfig {
  w: number;
  h: number;
  minW?: number;
  minH?: number;
}

/** A widget fed by a backend endpoint. C3 owns the actual fetching. */
export interface EndpointWidgetDataSource {
  kind: "endpoint";
  endpoint: string;
  params?: Record<string, unknown>;
  /** Polling cadence in ms (TanStack refetchInterval), when wanted. */
  refreshMs?: number;
}

/** A widget with no remote source (actions, static/presentational). */
export interface NoneWidgetDataSource {
  kind: "none";
}

/** Common data-source shape for every widget type except "table". */
export type WidgetDataSource = EndpointWidgetDataSource | NoneWidgetDataSource;

/**
 * Table pagination mode — REQUIRED on every table data source (A3
 * carry-over M2, the server-pagination trap in DataTable.tsx:82-88,
 * 214-225): DataTable's sort/filter/pagination row models operate on the
 * `rows` array it is given, and server pagination (total/onPageChange)
 * wins over client pagination. A TableWidget must therefore state its
 * mode explicitly; there is no safe default to guess:
 *
 * - `"client"`: the source returns the COMPLETE (filtered) result set.
 *   C3 mounts DataTable with client pagination; client sort/filter then
 *   correctly span the whole set.
 * - `"server"`: the source returns ONE page chunk plus a total. Page
 *   changes refetch, and sort/filter MUST be sent to the server as query
 *   params. Enabling client-side sorting/filtering over a server chunk
 *   would silently sort/filter only the current page (sort-on-page) —
 *   the validator rejects `clientSortable`/`clientFilterable` here.
 */
export type TablePaginationMode = "client" | "server";

/** Table data source: the common shapes plus the mandatory M2 mode. */
export type TableWidgetDataSource =
  | (EndpointWidgetDataSource & { pagination: TablePaginationMode })
  | (NoneWidgetDataSource & { pagination: TablePaginationMode });

/**
 * Inline AI-insight metadata (metadata only in C1; D4 renders). `enabled`
 * mounts the insight panel for the widget; `promptKey` selects a D2
 * prompt template (e.g. "anomaly"). An enabled insight must name a key.
 */
export interface WidgetAiInsightConfig {
  enabled: boolean;
  promptKey: string;
}

/**
 * Export capability flags (metadata only in C1; E3 implements the actual
 * PDF/Excel/CSV downloads and renders only what is flagged `true`).
 */
export interface WidgetExportCapability {
  pdf: boolean;
  excel: boolean;
  csv: boolean;
}

/**
 * KPI widget config. Values are addressed by key into the data source's
 * payload; the widget fetches nothing itself.
 *
 * Non-finite expectation (A3 carry-over M4): metric and trend values may
 * arrive as NaN, +/-Infinity, null or non-numeric (Sparkline/KPICard had
 * no guard in A3). C3 renderers MUST treat non-finite values as missing
 * — render a placeholder, never the literal "NaN"/"Infinity", and never
 * feed them into chart scales.
 */
export interface KpiWidgetConfig {
  metricKey?: string;
  unit?: string;
  /** Fraction digits for a numeric metric; finite integer >= 0. */
  decimals?: number;
  showTrend?: boolean;
  trendKey?: string;
}

/** Chart kinds C3 renders via Recharts. */
export type ChartType = "line" | "bar" | "area" | "pie";

/**
 * Chart widget config.
 *
 * Non-finite expectation (A3 carry-over M4): series values may arrive as
 * NaN, +/-Infinity, null or non-numeric. C3 renderers MUST drop or
 * gap-out non-finite points before they reach Recharts scales/domains —
 * never pass NaN/Infinity into a chart.
 */
export interface ChartWidgetConfig {
  chartType: ChartType;
  xKey?: string;
  seriesKeys?: readonly string[];
}

/**
 * Table widget config (see TablePaginationMode for the M2 contract; the
 * mode itself lives on the data source so config and fetch cannot drift).
 * `clientSortable`/`clientFilterable` map to DataTable's per-column
 * client-side sortable/filterable and are only meaningful — and only
 * accepted by the validator — with client pagination over a full set.
 */
export interface TableWidgetConfig {
  pageSize?: number;
  columnKeys?: readonly string[];
  clientSortable?: boolean;
  clientFilterable?: boolean;
}

/** List widget config (C3: virtualized/infinite list). */
export interface ListWidgetConfig {
  itemTitleKey?: string;
  itemSubtitleKey?: string;
  pageSize?: number;
  infiniteScroll?: boolean;
}

/** Calendar widget config (C3: month/week/day event view). */
export interface CalendarWidgetConfig {
  dateKey?: string;
  titleKey?: string;
  view?: "month" | "week" | "day";
}

/** Activity-feed widget config (C3: real-time stream, B2 hooks). */
export interface ActivityFeedWidgetConfig {
  kindKey?: string;
  textKey?: string;
  timestampKey?: string;
  filterTypes?: readonly string[];
}

/** One quick action; `permission` is a single catalog key (hasPerm). */
export interface QuickActionItem {
  id: string;
  label: string;
  href?: string;
  permission?: string;
}

/** Quick-actions widget config: role-filtered action buttons (cf. quick-actions.ts). */
export interface QuickActionsWidgetConfig {
  actions?: readonly QuickActionItem[];
}

/**
 * Progress-ring widget config. Non-finite expectation as in M4 above:
 * a NaN/Infinity value or target renders as missing, never as a ring arc.
 */
export interface ProgressRingWidgetConfig {
  valueKey?: string;
  targetKey?: string;
  unit?: string;
  decimals?: number;
}

/** AI-insight widget config; the prompt template is named by key (D2). */
export interface AiInsightWidgetConfig {
  promptKey: string;
}

/** Custom (tenant-defined) widget config; sandboxing is a C3 concern. */
export interface CustomWidgetConfig {
  componentKey?: string;
  url?: string;
}

/** Per-type config map, so C3 can type a definition by its `type`. */
export interface WidgetConfigByType {
  kpi: KpiWidgetConfig;
  chart: ChartWidgetConfig;
  table: TableWidgetConfig;
  list: ListWidgetConfig;
  calendar: CalendarWidgetConfig;
  "activity-feed": ActivityFeedWidgetConfig;
  "quick-actions": QuickActionsWidgetConfig;
  "progress-ring": ProgressRingWidgetConfig;
  "ai-insight": AiInsightWidgetConfig;
  custom: CustomWidgetConfig;
}

/**
 * Fields every widget definition carries (spec 6.2).
 *
 * `permissions` are catalog keys the user must ALL hold for the widget to
 * render (AND semantics, evaluated with hasPerm — a "*" entry satisfies
 * everything). An empty list means visible to any authenticated user.
 * Enforcement is always server-side (permissions.ts); this is UX gating.
 */
export interface WidgetDefinitionBase<TType extends WidgetType> {
  /** Unique definition id (e.g. "kpi-headcount"); the registry key. */
  id: string;
  type: TType;
  title: string;
  gridConfig: WidgetGridConfig;
  permissions: readonly string[];
  aiInsight?: WidgetAiInsightConfig;
  export?: WidgetExportCapability;
  /**
   * Outer frame drawn by the dashboard grid placement. "card" (default)
   * keeps the neutral placement card; "bare" renders the widget without a
   * frame so the widget content can draw its own card (used by the tenant
   * dashboard's ERP-style cards and standalone KPI tiles).
   */
  chrome?: "card" | "bare";
}

/** A KPI widget definition. */
export interface KpiWidgetDefinition extends WidgetDefinitionBase<"kpi"> {
  dataSource: WidgetDataSource;
  config: KpiWidgetConfig;
}

/** A chart widget definition. */
export interface ChartWidgetDefinition extends WidgetDefinitionBase<"chart"> {
  dataSource: WidgetDataSource;
  config: ChartWidgetConfig;
}

/**
 * A table widget definition. Its data source must declare the M2
 * pagination mode explicitly — see TablePaginationMode.
 */
export interface TableWidgetDefinition extends WidgetDefinitionBase<"table"> {
  dataSource: TableWidgetDataSource;
  config: TableWidgetConfig;
}

/** A list widget definition. */
export interface ListWidgetDefinition extends WidgetDefinitionBase<"list"> {
  dataSource: WidgetDataSource;
  config: ListWidgetConfig;
}

/** A calendar widget definition. */
export interface CalendarWidgetDefinition extends WidgetDefinitionBase<"calendar"> {
  dataSource: WidgetDataSource;
  config: CalendarWidgetConfig;
}

/** An activity-feed widget definition. */
export interface ActivityFeedWidgetDefinition extends WidgetDefinitionBase<"activity-feed"> {
  dataSource: WidgetDataSource;
  config: ActivityFeedWidgetConfig;
}

/** A quick-actions widget definition. */
export interface QuickActionsWidgetDefinition extends WidgetDefinitionBase<"quick-actions"> {
  dataSource: WidgetDataSource;
  config: QuickActionsWidgetConfig;
}

/** A progress-ring widget definition. */
export interface ProgressRingWidgetDefinition extends WidgetDefinitionBase<"progress-ring"> {
  dataSource: WidgetDataSource;
  config: ProgressRingWidgetConfig;
}

/** An AI-insight widget definition (rendered by D4, not C3). */
export interface AiInsightWidgetDefinition extends WidgetDefinitionBase<"ai-insight"> {
  dataSource: WidgetDataSource;
  config: AiInsightWidgetConfig;
}

/**
 * A custom widget definition (tenant admin only). The registry validator
 * rejects any custom definition whose `permissions` lack the
 * "settings:manage" catalog key (fix round 1, Important 1), so the gate
 * holds for concrete registrations, not just the seed default.
 */
export interface CustomWidgetDefinition extends WidgetDefinitionBase<"custom"> {
  dataSource: WidgetDataSource;
  config: CustomWidgetConfig;
}

/** Any built-in widget definition, discriminated by `type`. */
export type WidgetDefinition =
  | KpiWidgetDefinition
  | ChartWidgetDefinition
  | TableWidgetDefinition
  | ListWidgetDefinition
  | CalendarWidgetDefinition
  | ActivityFeedWidgetDefinition
  | QuickActionsWidgetDefinition
  | ProgressRingWidgetDefinition
  | AiInsightWidgetDefinition
  | CustomWidgetDefinition;

/**
 * A widget placed on a dashboard grid (C2 owns drag/resize/persistence).
 * Coordinates are grid units: x/y >= 0, w 1-12 columns, h >= 1 rows.
 */
export interface PlacedWidget {
  widgetId: string;
  x: number;
  y: number;
  w: number;
  h: number;
}

/**
 * A persisted dashboard layout. `userId` is absent for role-shared
 * default layouts (seeded by C4). `role` is deliberately a plain string
 * — an existing tenant role key (ROLE_PERMISSIONS) or a C4 dashboard
 * persona key — so this contract invents no second role model.
 * `version` is the layout schema version, bumped on shape changes.
 */
export interface DashboardLayout {
  userId?: string;
  role: string;
  widgets: PlacedWidget[];
  version: number;
}
