// Built-in dashboard widget library (Task C3, rulings P11/P12/P13/P16).
//
// Ten widgets on A3 data components (KPICard/ChartCard/DataTable),
// D4 AIInsightPanel (injected gateway) and E12 ExportButton. Every
// widget is props-only (the C4 page owns TanStack queries and passes
// data down; DashboardGrid's `renderWidget` in C2 is the mount seam:
// switch on `definition.type`, map `definition.config` to props).
// Shared contract per widget: header (title/icon), `loading` ->
// skeleton, `empty` -> EmptyState, `error` -> InlineErrorMessage,
// A3-M4 non-finite sanitization with dropped-count notes.

export { WidgetShell, WidgetSkeleton, WidgetStateView, hasWidgetState, widgetMinHeight, WIDGET_GRID_ROW_PX } from "./widget-shell";
export type { WidgetShellProps, WidgetStateProps } from "./widget-shell";

export {
  finitePercent,
  formatMetricValue,
  isFiniteNumber,
  sanitizeNumericSeries,
} from "./widget-utils";
export type { FormatMetricOptions, SanitizedSeries } from "./widget-utils";

export { KPIWidget } from "./kpi-widget";
export type { KPIWidgetProps } from "./kpi-widget";

export { ChartWidget } from "./chart-widget";
export type { ChartWidgetDataPoint, ChartWidgetProps, ChartWidgetSeries } from "./chart-widget";

export { TableWidget } from "./table-widget";
export type { TableWidgetProps } from "./table-widget";

export { ListWidget } from "./list-widget";
export type { ListWidgetItem, ListWidgetProps } from "./list-widget";

export { CalendarWidget } from "./calendar-widget";
export type { CalendarWidgetEvent, CalendarWidgetProps } from "./calendar-widget";

export { ActivityFeedWidget } from "./activity-feed-widget";
export type { ActivityFeedItem, ActivityFeedWidgetProps } from "./activity-feed-widget";

export { QuickActionsWidget } from "./quick-actions-widget";
export type { QuickAction, QuickActionsWidgetProps } from "./quick-actions-widget";

export { ProgressRingWidget } from "./progress-ring-widget";
export type { ProgressRingWidgetProps } from "./progress-ring-widget";

export { AIInsightWidget } from "./ai-insight-widget";
export type { AIInsightWidgetProps, InsightGateway } from "./ai-insight-widget";

export { CustomWidget } from "./custom-widget";
export type { CustomWidgetProps } from "./custom-widget";
