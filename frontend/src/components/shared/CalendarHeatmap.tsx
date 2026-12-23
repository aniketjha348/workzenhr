"use client";

// ERP CalendarHeatmap (ported from @erp/common data-display/CalendarHeatmap):
// contribution-style activity grid used for attendance/activity history.
// Rebuilt with WorkZen tokens + Radix tooltip, reduced-motion safe.

import { memo, useMemo } from "react";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { cn } from "@/shared/utils/cn";

export interface CalendarHeatmapDay {
  /** YYYY-MM-DD */
  date: string;
  value: number;
  label?: string;
}

export interface CalendarHeatmapProps {
  data: CalendarHeatmapDay[];
  startDate?: Date;
  endDate?: Date;
  colorScale?: string[];
  maxValue?: number;
  showMonthLabels?: boolean;
  showDayLabels?: boolean;
  cellSize?: number;
  cellGap?: number;
  className?: string;
}

const DEFAULT_COLORS = [
  "bg-muted",
  "bg-success/20",
  "bg-success/40",
  "bg-success/60",
  "bg-success/80",
  "bg-success",
];

const WEEKDAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

export const CalendarHeatmap = memo(function CalendarHeatmap({
  data,
  startDate: propStartDate,
  endDate: propEndDate,
  colorScale = DEFAULT_COLORS,
  maxValue = 100,
  showMonthLabels = true,
  showDayLabels = true,
  cellSize = 14,
  cellGap = 3,
  className,
}: CalendarHeatmapProps) {
  const { startDate, endDate, weeks } = useMemo(() => {
    const now = new Date();
    const end = propEndDate || now;
    const start = propStartDate || new Date(now.getFullYear(), now.getMonth() - 2, 1);
    const dataMap = new Map<string, CalendarHeatmapDay>();
    data.forEach((d) => dataMap.set(d.date, d));

    const weeksArray: Array<Array<{ date: Date; value: number; label?: string }>> = [];
    const current = new Date(start);
    current.setDate(current.getDate() - current.getDay());
    while (current <= end) {
      const week: Array<{ date: Date; value: number; label?: string }> = [];
      for (let i = 0; i < 7; i++) {
        const dateStr = current.toISOString().split("T")[0];
        const dayData = dataMap.get(dateStr);
        week.push({ date: new Date(current), value: dayData?.value ?? -1, label: dayData?.label });
        current.setDate(current.getDate() + 1);
      }
      weeksArray.push(week);
    }
    return { startDate: start, endDate: end, weeks: weeksArray };
  }, [data, propStartDate, propEndDate]);

  const getColor = (value: number): string => {
    if (value < 0) return "bg-transparent";
    if (value === 0) return colorScale[0];
    const percentage = (value / maxValue) * 100;
    if (percentage <= 25) return colorScale[1];
    if (percentage <= 50) return colorScale[2];
    if (percentage <= 75) return colorScale[3];
    if (percentage < 100) return colorScale[4];
    return colorScale[5];
  };

  const monthLabels = useMemo(() => {
    const labels: Array<{ month: string; index: number }> = [];
    let lastMonth = -1;
    weeks.forEach((week, weekIndex) => {
      const firstDayOfWeek = week[0].date;
      const month = firstDayOfWeek.getMonth();
      if (month !== lastMonth && firstDayOfWeek >= startDate) {
        labels.push({ month: MONTHS[month], index: weekIndex });
        lastMonth = month;
      }
    });
    return labels;
  }, [weeks, startDate]);

  return (
    <div className={cn("overflow-x-auto", className)}>
      <div className="inline-flex flex-col gap-1">
        {showMonthLabels && (
          <div className="ml-8 flex" style={{ gap: cellGap }}>
            {monthLabels.map((label, i) => (
              <div
                key={i}
                className="text-xs text-muted-foreground"
                style={{
                  marginLeft: i === 0 ? 0 : (label.index - (monthLabels[i - 1]?.index || 0) - 1) * (cellSize + cellGap),
                  width: cellSize,
                }}
              >
                {label.month}
              </div>
            ))}
          </div>
        )}

        <div className="flex">
          {showDayLabels && (
            <div className="mr-2 flex flex-col" style={{ gap: cellGap }}>
              {WEEKDAYS.map((day, i) => (
                <div
                  key={day}
                  className="text-right text-xs text-muted-foreground"
                  style={{ height: cellSize, lineHeight: `${cellSize}px` }}
                >
                  {i % 2 === 1 ? day : ""}
                </div>
              ))}
            </div>
          )}

          <div className="flex" style={{ gap: cellGap }}>
            {weeks.map((week, weekIndex) => (
              <div key={weekIndex} className="flex flex-col" style={{ gap: cellGap }}>
                {week.map((day, dayIndex) => {
                  const isOutOfRange = day.date < startDate || day.date > endDate;
                  const hasValue = !isOutOfRange && day.value >= 0;
                  const tooltipContent =
                    day.value >= 0 ? `${day.date.toLocaleDateString()}: ${day.label || `${day.value}%`}` : "";
                  const cell = (
                    <div
                      // The value lives only in the tooltip, so keyboard and
                      // screen-reader users need the cell itself focusable and
                      // named; Radix opens the tooltip on focus.
                      tabIndex={hasValue ? 0 : undefined}
                      aria-label={hasValue ? tooltipContent : undefined}
                      className={cn(
                        "rounded-sm transition-colors motion-safe:transition-transform",
                        getColor(isOutOfRange ? -1 : day.value),
                        hasValue && "cursor-pointer motion-safe:hover:scale-110"
                      )}
                      style={{ width: cellSize, height: cellSize }}
                    />
                  );
                  if (isOutOfRange || day.value < 0) {
                    return <div key={dayIndex}>{cell}</div>;
                  }
                  return (
                    <Tooltip key={dayIndex}>
                      <TooltipTrigger asChild>{cell}</TooltipTrigger>
                      <TooltipContent>{tooltipContent}</TooltipContent>
                    </Tooltip>
                  );
                })}
              </div>
            ))}
          </div>
        </div>

        <div className="ml-8 mt-2 flex items-center gap-2">
          <span className="text-xs text-muted-foreground">Less</span>
          {colorScale.map((color, i) => (
            <div key={i} className={cn("rounded-sm", color)} style={{ width: cellSize - 2, height: cellSize - 2 }} />
          ))}
          <span className="text-xs text-muted-foreground">More</span>
        </div>
      </div>
    </div>
  );
});
