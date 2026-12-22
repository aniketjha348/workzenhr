"use client";

// ERP AttendanceStatusBadge (ported from @erp/common): semantic attendance
// pill with icon + label on WorkZen status tokens.

import { memo } from "react";
import { Ban, Check, Clock, Plane, X, type LucideIcon } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export type AttendanceStatus =
  | "present"
  | "absent"
  | "late"
  | "excused"
  | "holiday"
  | "half_day"
  | "on_leave"
  | "not_marked";

export interface AttendanceStatusBadgeProps {
  status: AttendanceStatus;
  size?: "sm" | "md" | "lg";
  showLabel?: boolean;
  showIcon?: boolean;
  animated?: boolean;
  className?: string;
}

const statusConfigs: Record<
  AttendanceStatus,
  { label: string; icon: LucideIcon; classes: string }
> = {
  present: { label: "Present", icon: Check, classes: "bg-success-subtle text-success border-success/30" },
  absent: { label: "Absent", icon: X, classes: "bg-danger-subtle text-danger border-danger/30" },
  late: { label: "Late", icon: Clock, classes: "bg-warning-subtle text-warning-foreground dark:text-warning border-warning/30" },
  excused: { label: "Excused", icon: Ban, classes: "bg-info-subtle text-info border-info/30" },
  holiday: { label: "Holiday", icon: Ban, classes: "bg-primary/10 text-primary-strong border-primary/25" },
  half_day: { label: "Half day", icon: Clock, classes: "bg-warning-subtle text-warning-foreground dark:text-warning border-warning/30" },
  on_leave: { label: "On leave", icon: Plane, classes: "bg-info-subtle text-info border-info/30" },
  not_marked: { label: "Not marked", icon: Clock, classes: "bg-muted text-muted-foreground border-border" },
};

const sizeClasses = {
  sm: "px-2 py-0.5 text-xs gap-1",
  md: "px-2.5 py-1 text-sm gap-1.5",
  lg: "px-3 py-1.5 text-base gap-2",
};

const iconSizes = { sm: 12, md: 14, lg: 16 };

export const AttendanceStatusBadge = memo(function AttendanceStatusBadge({
  status,
  size = "md",
  showLabel = true,
  showIcon = true,
  animated = true,
  className,
}: AttendanceStatusBadgeProps) {
  const config = statusConfigs[status];
  const Icon = config.icon;
  return (
    <span
      className={cn(
        "inline-flex items-center rounded-full border font-medium",
        config.classes,
        sizeClasses[size],
        animated && "motion-safe:animate-in motion-safe:fade-in-0 motion-safe:zoom-in-95",
        className
      )}
    >
      {showIcon && <Icon size={iconSizes[size]} aria-hidden="true" />}
      {showLabel && <span>{config.label}</span>}
    </span>
  );
});
