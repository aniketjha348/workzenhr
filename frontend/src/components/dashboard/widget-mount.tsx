"use client";

// Definition -> props mount seam (Tasks C3+C4): C3 widgets are
// props-only and fetch nothing; C2's DashboardGrid renders containers
// and exposes `renderWidget({placed, definition})`. This module is the
// pure mapping between the two — `resolveWidgetProps(definition, input,
// placed?)` turns a C1 WidgetDefinition (+ caller-resolved data) into
// the exact props object for its C3 widget, and `DashboardWidget`
// renders it. The page that mounts the grid (DashboardPage/F — NOT
// rewired by this task) owns TanStack queries/polling and supplies
// `WidgetMountInput` per placed widget id:
//
//   <DashboardGrid
//     layout={loadLayout(roleKey, defaultDashboardLayout(roleKey))}
//     widgets={visibleDefinitions}
//     renderWidget={({ placed, definition }) => (
//       <DashboardWidget definition={definition} placed={placed}
//                        input={dataByWidgetId[placed.widgetId]} />
//     )}
//   />
//
// Registry metadata governs: titles, per-type config (unit/decimals,
// chartType/xKey/seriesKeys, pageSize, filterTypes, promptKey), grid
// floors and export capability flags come from the definition; values,
// rows, items and handlers come from the caller's input. A3-M2: the
// table pagination mode is read from `definition.dataSource.pagination`
// (never guessed) and client sort/filter flags are forwarded ONLY in
// client mode — the C3 TableWidget strips them in server mode as well,
// but the seam stays clean independently of the component guard.
// Missing input data defaults to empty collections, so every widget
// derives its honest empty state instead of fake content.

import type { ReactNode } from "react";

import type { Column } from "@/components/shared/DataTable";
import type { InsightContextInput } from "@/lib/ai/context";
import type { ExportFormat } from "@/lib/export/export-service";
import type {
  PlacedWidget,
  WidgetDefinition,
  WidgetExportCapability,
} from "@/lib/widgets/types";

import {
  ActivityFeedWidget,
  AIInsightWidget,
  CalendarWidget,
  ChartWidget,
  CustomWidget,
  KPIWidget,
  ListWidget,
  ProgressRingWidget,
  QuickActionsWidget,
  TableWidget,
  type ActivityFeedItem,
  type ActivityFeedWidgetProps,
  type AIInsightWidgetProps,
  type CalendarWidgetEvent,
  type CalendarWidgetProps,
  type ChartWidgetDataPoint,
  type ChartWidgetProps,
  type ChartWidgetSeries,
  type CustomWidgetProps,
  type InsightGateway,
  type KPIWidgetProps,
  type ListWidgetItem,
  type ListWidgetProps,
  type ProgressRingWidgetProps,
  type QuickAction,
  type QuickActionsWidgetProps,
  type TableWidgetProps,
  type WidgetStateProps,
} from "./widgets";
import type { AIInsightFeedback } from "./widgets/ai-insight-widget";
import type { InsightRequest, InsightResult } from "@/lib/ai/neon-gateway";

// Outside /api/* on purpose: the ALB and next.config /api/* rewrites forward
// to the Java backend, so an /api/v1/... route here was shadowed (backend
// 404). The Next route validates the session cookie server-side and owns the
// gateway key.
const INSIGHT_ENDPOINT = "/ai/insights";

/**
 * Production gateway for AI insights: POST the rendered prompt pair to the
 * server-side insight route (which owns NEON_AI_API_KEY server-side). Never
 * throws for data/transport problems; a network failure surfaces as
 * { status: "error" } so the panel shows its retry posture, and an
 * unconfigured gateway surfaces as { status: "unavailable" } (the route's
 * own contract) so the UI never fabricates an answer.
 *
 * Only the route's typed contract ({status: ok|unavailable|error, reason}) is
 * consumed. A raw backend envelope ({success:false, error:"..."}) from any
 * proxy/misconfiguration is shown as the generic retry message, never echoed
 * to the user.
 */
export async function serverInsightGateway(req: InsightRequest): Promise<InsightResult> {
  try {
    const response = await fetch(INSIGHT_ENDPOINT, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ system: req.system, user: req.user }),
      credentials: "same-origin",
    });
    const payload: unknown = await response.json().catch(() => null);
    const record = typeof payload === "object" && payload !== null ? (payload as Record<string, unknown>) : {};
    if (response.ok && record.status === "ok" && typeof record.text === "string" && record.text.trim() !== "") {
      return {
        status: "ok",
        text: record.text,
        model: typeof record.model === "string" ? record.model : "",
      };
    }
    if (response.ok && record.status === "unavailable" && typeof record.reason === "string") {
      return { status: "unavailable", reason: record.reason };
    }
    if (record.status === "error" && typeof record.reason === "string" && record.reason.trim() !== "") {
      return { status: "error", reason: record.reason };
    }
    return { status: "error", reason: "Could not generate insight. Please try again." };
  } catch {
    return { status: "error", reason: "Could not reach the AI service. Check your connection and try again." };
  }
}

/**
 * Caller-resolved data + handlers for ONE placed widget. The page owns
 * fetching (queries keyed by the definition's dataSource) and passes
 * the resolved slice for its widget id; everything is optional —
 * absent data renders the widget's empty state. `table` carries the
 * generic DataTable surface (columns/rows are caller-shaped records).
 */
export interface WidgetMountInput extends WidgetStateProps {
  /** kpi value / progress-ring value (formatted by the widget, M4-safe). */
  value?: number | string | null;
  /** progress-ring denominator. */
  target?: number | null;
  /** kpi trend series (non-finite points dropped by the widget, M4). */
  trend?: readonly unknown[];
  hint?: ReactNode;
  /** chart rows (complete in-hand series) + optional explicit series. */
  chartData?: readonly ChartWidgetDataPoint[];
  series?: readonly ChartWidgetSeries[];
  /** table surface; pagination mode itself comes from the definition. */
  table?: {
    columns?: readonly Column<Record<string, unknown>>[];
    rows?: readonly Record<string, unknown>[];
    total?: number;
    page?: number;
    onPageChange?: (page: number) => void;
    exportRows?: readonly Record<string, unknown>[];
    rowKey?: (row: Record<string, unknown>, index: number) => string;
    onRowClick?: (row: Record<string, unknown>) => void;
  };
  listItems?: readonly ListWidgetItem[];
  activityItems?: readonly ActivityFeedItem[];
  events?: readonly CalendarWidgetEvent[];
  /** Controlled calendar month (uncontrolled when omitted). */
  month?: Date;
  onMonthChange?: (month: Date) => void;
  /** Rich quick actions (icon/handlers); win over definition config actions. */
  actions?: readonly QuickAction[];
  /** User grants for quick-action permission gating (hasPerm model). */
  permissions?: string[] | null;
  /** Drill-down / row / event callbacks wired by the mounting page. */
  onSelect?: () => void;
  onItemSelect?: (item: ListWidgetItem) => void;
  onEventSelect?: (event: CalendarWidgetEvent) => void;
  /** Activity feed live subscription (B2 stream; opt-in, default off). */
  live?: boolean;
  /** AI insight: D1 context + injected gateway (see ai-insight-widget). */
  insightContext?: InsightContextInput;
  gateway?: InsightGateway;
  onFeedback?: (feedback: AIInsightFeedback) => void;
  /** Custom widget content slot (tenant-supplied block). */
  customChildren?: ReactNode;
  /** Header slots forwarded to the widget shell. */
  action?: ReactNode;
  exportSlot?: ReactNode;
}

/** Discriminated mapping result: the C3 props for `definition.type`. */
export type ResolvedWidgetProps =
  | { type: "kpi"; props: KPIWidgetProps }
  | { type: "chart"; props: ChartWidgetProps }
  | { type: "table"; props: TableWidgetProps<Record<string, unknown>> }
  | {
      type: "ai-insight";
      props: Omit<AIInsightWidgetProps, "context"> & {
        context?: InsightContextInput;
      };
    }
  | { type: "list"; props: ListWidgetProps }
  | { type: "calendar"; props: CalendarWidgetProps }
  | { type: "activity-feed"; props: ActivityFeedWidgetProps }
  | { type: "quick-actions"; props: QuickActionsWidgetProps }
  | { type: "progress-ring"; props: ProgressRingWidgetProps }
  | { type: "custom"; props: CustomWidgetProps };

function exportFormatsFor(
  capability: WidgetExportCapability | undefined,
): ExportFormat[] {
  if (!capability) return [];
  return (["pdf", "excel", "csv"] as const).filter((f) => capability[f]);
}

function stateProps(input: WidgetMountInput) {
  return {
    loading: input.loading,
    empty: input.empty,
    error: input.error,
    onRetry: input.onRetry,
    emptyTitle: input.emptyTitle,
    emptyDescription: input.emptyDescription,
  };
}

/**
 * Pure definition -> props mapping. `placed` (when supplied) overrides
 * the grid footprint w/h so height-derived rendering (charts) follows
 * the actual placement; min floors stay the definition's. Never
 * mutates inputs; missing data -> empty collections.
 */
export function resolveWidgetProps(
  definition: WidgetDefinition,
  input: WidgetMountInput = {},
  placed?: PlacedWidget,
): ResolvedWidgetProps {
  const gridConfig = placed
    ? {
        w: placed.w,
        h: placed.h,
        minW: definition.gridConfig.minW,
        minH: definition.gridConfig.minH,
      }
    : definition.gridConfig;
  const state = stateProps(input);
  const exportFormats = exportFormatsFor(definition.export);
  const exportable = exportFormats.length > 0;

  switch (definition.type) {
    case "kpi":
      return {
        type: "kpi",
        props: {
          title: definition.title,
          value: input.value,
          unit: definition.config.unit,
          decimals: definition.config.decimals,
          showTrend: definition.config.showTrend,
          hint: input.hint,
          trend: input.trend,
          onSelect: input.onSelect,
          gridConfig,
          ...state,
        },
      };
    case "chart":
      return {
        type: "chart",
        props: {
          title: definition.title,
          chartType: definition.config.chartType,
          data: input.chartData ?? [],
          xKey: definition.config.xKey,
          seriesKeys: definition.config.seriesKeys,
          series: input.series,
          action: input.action,
          exportSlot: input.exportSlot,
          exportable,
          exportFormats,
          gridConfig,
          ...state,
        },
      };
    case "table": {
      // M2: mode from the definition, client flags forwarded only in
      // client mode (see module header).
      const paginationMode = definition.dataSource.pagination;
      const isClient = paginationMode === "client";
      return {
        type: "table",
        props: {
          title: definition.title,
          action: input.action,
          exportSlot: input.exportSlot,
          columns: input.table?.columns ?? [],
          rows: input.table?.rows ?? [],
          paginationMode,
          clientSortable: isClient ? definition.config.clientSortable : undefined,
          clientFilterable: isClient
            ? definition.config.clientFilterable
            : undefined,
          pageSize: definition.config.pageSize,
          total: input.table?.total,
          page: input.table?.page,
          onPageChange: input.table?.onPageChange,
          rowKey: input.table?.rowKey,
          onRowClick: input.table?.onRowClick,
          exportable,
          exportRows: input.table?.exportRows,
          exportFormats,
          gridConfig,
          ...state,
        },
      };
    }
    case "list":
      return {
        type: "list",
        props: {
          title: definition.title,
          action: input.action,
          exportSlot: input.exportSlot,
          items: input.listItems ?? [],
          pageSize: definition.config.pageSize,
          onItemSelect: input.onItemSelect,
          gridConfig,
          ...state,
        },
      };
    case "calendar":
      return {
        type: "calendar",
        props: {
          title: definition.title,
          action: input.action,
          exportSlot: input.exportSlot,
          events: input.events ?? [],
          month: input.month,
          onMonthChange: input.onMonthChange,
          onEventSelect: input.onEventSelect,
          gridConfig,
          ...state,
        },
      };
    case "activity-feed":
      return {
        type: "activity-feed",
        props: {
          title: definition.title,
          action: input.action,
          exportSlot: input.exportSlot,
          items: input.activityItems ?? [],
          filterTypes: definition.config.filterTypes,
          live: input.live,
          gridConfig,
          ...state,
        },
      };
    case "quick-actions":
      return {
        type: "quick-actions",
        props: {
          title: definition.title,
          action: input.action,
          exportSlot: input.exportSlot,
          actions:
            input.actions ??
            (definition.config.actions ?? []).map((a) => ({
              id: a.id,
              label: a.label,
              href: a.href,
              permission: a.permission,
            })),
          permissions: input.permissions,
          gridConfig,
          ...state,
        },
      };
    case "progress-ring":
      return {
        type: "progress-ring",
        props: {
          title: definition.title,
          action: input.action,
          exportSlot: input.exportSlot,
          value:
            typeof input.value === "number"
              ? input.value
              : input.value === null
                ? null
                : undefined,
          target: input.target,
          unit: definition.config.unit,
          decimals: definition.config.decimals,
          hint: input.hint,
          gridConfig,
          ...state,
        },
      };
    case "ai-insight":
      return {
        type: "ai-insight",
        props: {
          title: definition.title,
          promptKey:
            definition.config.promptKey ??
            definition.aiInsight?.promptKey ??
            "anomaly",
          context: input.insightContext,
          gateway: input.gateway,
          onFeedback: input.onFeedback,
          gridConfig,
          ...state,
        },
      };
    case "custom":
      return {
        type: "custom",
        props: {
          title: definition.title,
          action: input.action,
          exportSlot: input.exportSlot,
          children: input.customChildren,
          gridConfig,
          ...state,
        },
      };
  }
}

export interface DashboardWidgetProps {
  /** Definition for the placed widget (undefined = unknown id fallback). */
  definition: WidgetDefinition | undefined;
  /** Placement from DashboardGrid (grid footprint override). */
  placed?: PlacedWidget;
  /** Resolved input for this widget (wins over dataByWidgetId). */
  input?: WidgetMountInput;
  /** Inputs keyed by definition/placement widget id. */
  dataByWidgetId?: Record<string, WidgetMountInput>;
}

/**
 * Renders one placed widget: resolves props via `resolveWidgetProps`
 * and mounts the matching C3 widget. Unknown definitions render the
 * placed id as a plain fallback (never crash the grid). AI-insight
 * without a caller-supplied D1 context renders an honest unavailable
 * note instead of a panel that could only fail.
 */
export function DashboardWidget({
  definition,
  placed,
  input,
  dataByWidgetId,
}: DashboardWidgetProps) {
  // Own-key lookup only (same I1 class as role-layouts): a plain
  // caller record keyed by widget id would otherwise surface
  // Object.prototype members for ids like "toString" as fake input.
  const lookupById = (id: string): WidgetMountInput | undefined =>
    dataByWidgetId && Object.hasOwn(dataByWidgetId, id)
      ? dataByWidgetId[id]
      : undefined;
  const resolvedInput =
    input ??
    (definition ? lookupById(definition.id) : undefined) ??
    (placed ? lookupById(placed.widgetId) : undefined);

  if (!definition) {
    return (
      <div
        data-widget-unknown
        className="flex h-full flex-col gap-1 p-4"
      >
        <p className="font-medium break-words">
          {placed?.widgetId ?? "Unknown widget"}
        </p>
      </div>
    );
  }

  const resolved = resolveWidgetProps(definition, resolvedInput, placed);

  switch (resolved.type) {
    case "kpi":
      return <KPIWidget {...resolved.props} />;
    case "chart":
      return <ChartWidget {...resolved.props} />;
    case "table":
      return <TableWidget {...resolved.props} />;
    case "list":
      return <ListWidget {...resolved.props} />;
    case "calendar":
      return <CalendarWidget {...resolved.props} />;
    case "activity-feed":
      return <ActivityFeedWidget {...resolved.props} />;
    case "quick-actions":
      return <QuickActionsWidget {...resolved.props} />;
    case "progress-ring":
      return <ProgressRingWidget {...resolved.props} />;
    case "ai-insight":
      if (!resolved.props.context) {
        return (
          <CustomWidget title={resolved.props.title ?? definition.title} gridConfig={resolved.props.gridConfig}>
            <p className="text-muted-foreground text-sm">
              AI insights are unavailable for this widget.
            </p>
          </CustomWidget>
        );
      }
      return <AIInsightWidget {...resolved.props} context={resolved.props.context} />;
    case "custom":
      return <CustomWidget {...resolved.props} />;
  }
}
