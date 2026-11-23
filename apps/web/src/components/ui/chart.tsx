"use client"

// Thin barrel: implementations live in ./chart/.
// All original exports are preserved so existing import paths keep working.
export type { ChartConfig } from "./chart/chart-context"
export {
  ChartContainer,
  ChartStyle,
  useChart,
} from "./chart/chart-context"
export { ChartTooltip, ChartTooltipContent } from "./chart/chart-tooltip"
export { ChartLegend, ChartLegendContent } from "./chart/chart-legend"
