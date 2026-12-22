"use client";

// ERP MetricCard (ported from @erp/common data-display/MetricCard) on
// WorkZen tokens. Compact animated metric tile: tinted icon chip, label,
// value with optional trend arrow and description.

import { memo } from "react";
import { motion, useReducedMotion } from "framer-motion";
import type { LucideIcon } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export interface MetricCardProps {
  label: string;
  value: string | number;
  icon?: LucideIcon;
  iconColor?: string;
  iconBgColor?: string;
  trend?: "up" | "down" | "neutral";
  trendValue?: string;
  description?: string;
  onClick?: () => void;
  className?: string;
}

export const MetricCard = memo(function MetricCard({
  label,
  value,
  icon: Icon,
  iconColor = "text-primary-strong",
  iconBgColor = "bg-primary/10",
  trend,
  trendValue,
  description,
  onClick,
  className,
}: MetricCardProps) {
  const reduced = useReducedMotion();
  const trendColors = {
    up: "text-success",
    down: "text-danger",
    neutral: "text-muted-foreground",
  };

  const shellClass = cn(
    "rounded-lg border border-border bg-card p-4 text-card-foreground transition-colors duration-200",
    onClick &&
      "w-full cursor-pointer text-left hover:border-primary/35 hover:bg-muted/50 focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50",
    className
  );
  const body = (
    <div className="flex items-center justify-between">
      <div className="flex items-center gap-3">
        {Icon && (
          <div className={cn("rounded-lg p-2 ring-1 ring-inset ring-black/5 dark:ring-white/10", iconBgColor)}>
            <Icon className={cn("h-4 w-4", iconColor)} aria-hidden="true" />
          </div>
        )}
        <div className="min-w-0">
          <p className="text-xs text-muted-foreground">{label}</p>
          <div className="flex items-baseline gap-2">
            <p className="text-xl font-bold text-foreground tabular-nums">{value}</p>
            {trend && trendValue && (
              <span className={cn("text-xs font-medium", trendColors[trend])}>
                {trend === "up" ? "↑" : trend === "down" ? "↓" : "→"} {trendValue}
              </span>
            )}
          </div>
          {description && <p className="mt-0.5 text-xs text-muted-foreground">{description}</p>}
        </div>
      </div>
    </div>
  );

  if (onClick) {
    return (
      <motion.button
        type="button"
        data-no-press=""
        initial={reduced ? false : { opacity: 0, y: 10 }}
        animate={{ opacity: 1, y: 0 }}
        whileHover={!reduced ? { y: -2, scale: 1.01 } : undefined}
        whileTap={!reduced ? { scale: 0.99 } : undefined}
        onClick={onClick}
        className={shellClass}
      >
        {body}
      </motion.button>
    );
  }

  return (
    <motion.div
      initial={reduced ? false : { opacity: 0, y: 10 }}
      animate={{ opacity: 1, y: 0 }}
      className={shellClass}
    >
      {body}
    </motion.div>
  );
});
