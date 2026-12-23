"use client";

// ERP StatProgressCard (ported from @erp/common data-display/StatProgressCard):
// stat card with a goal progress bar and optional trend pill.

import { memo } from "react";
import { motion, useReducedMotion } from "framer-motion";
import { Minus, TrendingDown, TrendingUp, type LucideIcon } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export interface StatProgressCardProps {
  title: string;
  value: string | number;
  maxValue?: number;
  suffix?: string;
  icon?: LucideIcon;
  trend?: { value: number; label?: string };
  progressColor?: string;
  variant?: "default" | "primary" | "success" | "warning" | "error";
  showProgress?: boolean;
  className?: string;
}

const variantStyles: Record<
  NonNullable<StatProgressCardProps["variant"]>,
  { iconBg: string; iconColor: string; progressBg: string }
> = {
  default: { iconBg: "bg-muted", iconColor: "text-muted-foreground", progressBg: "bg-primary" },
  primary: { iconBg: "bg-primary/10", iconColor: "text-primary-strong", progressBg: "bg-primary" },
  success: { iconBg: "bg-success-subtle", iconColor: "text-success", progressBg: "bg-success" },
  warning: { iconBg: "bg-warning-subtle", iconColor: "text-warning-foreground dark:text-warning", progressBg: "bg-warning" },
  error: { iconBg: "bg-danger-subtle", iconColor: "text-danger", progressBg: "bg-danger" },
};

export const StatProgressCard = memo(function StatProgressCard({
  title,
  value,
  maxValue = 100,
  suffix,
  icon: Icon,
  trend,
  progressColor,
  variant = "default",
  showProgress = true,
  className,
}: StatProgressCardProps) {
  const reduced = useReducedMotion();
  const styles = variantStyles[variant];
  const numericValue = typeof value === "string" ? parseFloat(value) || 0 : value;
  const percentage = Math.min(100, Math.max(0, maxValue > 0 ? (numericValue / maxValue) * 100 : 0));
  const direction = (trend?.value ?? 0) === 0 ? "neutral" : (trend?.value ?? 0) > 0 ? "up" : "down";
  const TrendIcon = direction === "up" ? TrendingUp : direction === "down" ? TrendingDown : Minus;
  const trendClass =
    direction === "up"
      ? "bg-success-subtle text-success"
      : direction === "down"
        ? "bg-danger-subtle text-danger"
        : "bg-muted text-muted-foreground";

  return (
    <motion.div
      initial={reduced ? false : { opacity: 0, y: 20 }}
      animate={{ opacity: 1, y: 0 }}
      whileHover={reduced ? undefined : { y: -2 }}
      transition={{ duration: 0.3 }}
      className={cn(
        "rounded-lg border border-border bg-card p-5 text-card-foreground shadow-card transition-shadow hover:shadow-pop",
        className
      )}
    >
      <div className="mb-3 flex items-center justify-between">
        <span className="text-sm font-medium text-muted-foreground">{title}</span>
        {Icon && (
          <div className={cn("rounded-lg p-2.5", styles.iconBg)}>
            <Icon className={cn("h-[18px] w-[18px]", styles.iconColor)} aria-hidden="true" />
          </div>
        )}
      </div>

      <div className="mb-3 flex items-baseline gap-1">
        <span className="text-3xl font-bold text-foreground tabular-nums">{value}</span>
        {suffix && <span className="text-lg text-muted-foreground">{suffix}</span>}
      </div>

      {showProgress && (
        <div className="space-y-1.5">
          <div
            role="progressbar"
            aria-label={`${title} progress`}
            aria-valuenow={Math.round(percentage)}
            aria-valuemin={0}
            aria-valuemax={100}
            className="h-2 overflow-hidden rounded-full bg-muted"
          >
            <motion.div
              // scaleX instead of width: a transform skips layout on every frame.
              initial={reduced ? false : { scaleX: 0 }}
              animate={{ scaleX: percentage / 100 }}
              style={{ transformOrigin: "left" }}
              transition={{ duration: reduced ? 0 : 0.24, ease: "easeOut" }}
              className={cn("h-full w-full rounded-full", progressColor || styles.progressBg)}
            />
          </div>
          <div className="flex items-center justify-between text-xs">
            <span className="text-muted-foreground">
              {percentage.toFixed(1)}% of {maxValue}
            </span>
            {trend && (
              <span className={cn("inline-flex items-center gap-1 rounded-full px-2 py-0.5 font-medium", trendClass)}>
                <TrendIcon className="h-3 w-3" aria-hidden="true" />
                {Math.abs(trend.value)}%
                {trend.label && <span className="ml-1 text-muted-foreground">{trend.label}</span>}
              </span>
            )}
          </div>
        </div>
      )}
    </motion.div>
  );
});
