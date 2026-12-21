"use client";

// ERP StatsCard (ported from @erp/common data-display/StatsCard): larger
// dashboard stat card with tinted icon circle, trend pill and loading
// skeleton, rebuilt on WorkZen semantic tokens.

import { memo, type ReactNode } from "react";
import { motion, useReducedMotion } from "framer-motion";
import { Minus, TrendingDown, TrendingUp } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export interface StatsCardProps {
  title: string;
  value: string | number;
  icon?: ReactNode;
  /** Optional supporting line under the value (HRMS extension). */
  hint?: ReactNode;
  trend?: { value: number; label?: string };
  variant?: "default" | "primary" | "success" | "warning" | "error";
  loading?: boolean;
  className?: string;
}

const variantStyles: Record<
  NonNullable<StatsCardProps["variant"]>,
  { iconBg: string; iconColor: string }
> = {
  default: { iconBg: "bg-muted", iconColor: "text-muted-foreground" },
  primary: { iconBg: "bg-primary/10", iconColor: "text-primary-strong" },
  success: { iconBg: "bg-success-subtle", iconColor: "text-success" },
  warning: { iconBg: "bg-warning-subtle", iconColor: "text-warning-foreground dark:text-warning" },
  error: { iconBg: "bg-danger-subtle", iconColor: "text-danger" },
};

export const StatsCard = memo(function StatsCard({
  title,
  value,
  icon,
  hint,
  trend,
  variant = "default",
  loading = false,
  className,
}: StatsCardProps) {
  const reduced = useReducedMotion();
  const styles = variantStyles[variant];
  const direction = (trend?.value ?? 0) === 0 ? "neutral" : (trend?.value ?? 0) > 0 ? "up" : "down";
  const TrendIcon = direction === "up" ? TrendingUp : direction === "down" ? TrendingDown : Minus;
  const trendClass =
    direction === "up"
      ? "bg-success-subtle text-success"
      : direction === "down"
        ? "bg-danger-subtle text-danger"
        : "bg-muted text-muted-foreground";

  if (loading) {
    return (
      <div className={cn("rounded-2xl border border-border bg-card p-6", className)} aria-busy="true">
        <div className="animate-pulse">
          <div className="mb-3 flex items-center justify-between">
            <div className="h-4 w-24 rounded bg-muted" />
            <div className="h-10 w-10 rounded-full bg-muted" />
          </div>
          <div className="mb-2 h-8 w-20 rounded bg-muted" />
          <div className="h-4 w-16 rounded bg-muted" />
        </div>
      </div>
    );
  }

  return (
    <motion.div
      initial={reduced ? false : { opacity: 0, y: 20 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: reduced ? 0 : 0.3 }}
      className={cn(
        "rounded-2xl border border-border bg-card p-6 text-card-foreground shadow-card transition-shadow hover:shadow-pop",
        className
      )}
    >
      <div className="mb-4 flex items-center justify-between">
        <span className="text-sm font-semibold text-muted-foreground">{title}</span>
        {icon && (
          <div className={cn("rounded-full p-3 ring-1 ring-inset ring-black/5 dark:ring-white/10", styles.iconBg)}>
            <span className={styles.iconColor}>{icon}</span>
          </div>
        )}
      </div>
      <div className="mb-2 text-2xl font-semibold tracking-tight text-foreground tabular-nums">{value}</div>
      {hint && <p className="mb-2 text-xs text-muted-foreground">{hint}</p>}
      {trend && (
        <div className="flex items-center gap-2">
          <span className={cn("inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-xs font-medium", trendClass)}>
            <TrendIcon className="h-3 w-3" aria-hidden="true" />
            {Math.abs(trend.value)}%
          </span>
          {trend.label && <span className="text-xs text-muted-foreground">{trend.label}</span>}
        </div>
      )}
    </motion.div>
  );
});
