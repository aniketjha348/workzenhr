"use client";

// ERP AttendanceDateNavigator (ported from @erp/common): previous/next day
// arrows around a native date input.

import { Calendar, ChevronLeft, ChevronRight } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export interface AttendanceDateNavigatorProps {
  date: string;
  onChange: (date: string) => void;
  onNavigate: (days: number) => void;
  disableForward?: boolean;
  maxDate?: string;
  /** Accessible name for the date input; default "Date". */
  ariaLabel?: string;
  className?: string;
}

const arrowClass =
  "flex h-10 w-10 items-center justify-center rounded-lg text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:pointer-events-none disabled:opacity-50 max-sm:h-11 max-sm:w-11";

export function AttendanceDateNavigator({
  date,
  onChange,
  onNavigate,
  disableForward = false,
  maxDate,
  ariaLabel = "Date",
  className,
}: AttendanceDateNavigatorProps) {
  return (
    <div className={cn("flex items-center gap-2", className)}>
      <button type="button" className={arrowClass} onClick={() => onNavigate(-1)} aria-label="Previous day">
        <ChevronLeft className="h-4 w-4" aria-hidden="true" />
      </button>
      <div className="flex h-10 items-center gap-2 rounded-lg bg-muted/40 px-3 transition-colors focus-within:ring-2 focus-within:ring-ring/50 max-sm:h-11">
        <Calendar className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
        <input
          type="date"
          aria-label={ariaLabel}
          value={date}
          max={maxDate}
          onChange={(e) => onChange(e.target.value)}
          className="h-full w-[130px] bg-transparent text-base font-medium text-foreground outline-none sm:text-sm"
        />
      </div>
      <button
        type="button"
        className={arrowClass}
        onClick={() => onNavigate(1)}
        disabled={disableForward}
        aria-label="Next day"
      >
        <ChevronRight className="h-4 w-4" aria-hidden="true" />
      </button>
    </div>
  );
}
