"use client";

import { memo } from "react";
import { motion, useReducedMotion } from "framer-motion";
import { ArrowDownRight, ArrowRight, ArrowUpRight } from "lucide-react";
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

const TREND_META = {
  up: { icon: ArrowUpRight, className: "border-success/20 bg-success-subtle text-success" },
  down: { icon: ArrowDownRight, className: "border-danger/20 bg-danger-subtle text-danger" },
  neutral: { icon: ArrowRight, className: "border-border bg-muted/70 text-muted-foreground" },
} as const;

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
  const trendMeta = trend ? TREND_META[trend] : undefined;
  const TrendIcon = trendMeta?.icon;

  const shellClass = cn(
    "group relative isolate min-h-[132px] overflow-hidden rounded-xl border border-border/80 bg-card p-4 text-card-foreground shadow-card transition-[transform,border-color,box-shadow,background-color] duration-(--motion-duration-standard) sm:p-5",
    onClick && "w-full cursor-pointer text-left hover:-translate-y-0.5 hover:border-primary/30 hover:shadow-pop focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50",
    className,
  );

  const body = (
    <>
      <span aria-hidden="true" className="pointer-events-none absolute -right-8 -top-10 -z-10 h-28 w-28 rounded-full bg-primary/[0.045] blur-2xl transition-colors group-hover:bg-primary/[0.08]" />
      <div className="flex items-start justify-between gap-3">
        <p className="min-w-0 pt-1 text-[13px] font-medium leading-5 tracking-[0.01em] text-muted-foreground">{label}</p>
        {Icon && (
          <span className={cn("flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-border/50 shadow-xs", iconBgColor)}>
            <Icon className={cn("h-[18px] w-[18px]", iconColor)} aria-hidden="true" />
          </span>
        )}
      </div>
      <div className="mt-4 flex min-w-0 items-end justify-between gap-2">
        <p className="min-w-0 truncate text-[1.7rem] font-semibold leading-none tracking-[-0.04em] tabular-nums text-foreground sm:text-3xl">{value}</p>
        {trendMeta && TrendIcon && trendValue && (
          <span className={cn("inline-flex shrink-0 items-center gap-1 rounded-full border px-2 py-1 text-[11px] font-semibold leading-none tabular-nums", trendMeta.className)}>
            <TrendIcon className="h-3 w-3" aria-hidden="true" />
            {trendValue}
          </span>
        )}
      </div>
      {description && <p className="mt-2 truncate text-xs leading-5 text-muted-foreground">{description}</p>}
    </>
  );

  if (onClick) {
    return (
      <motion.button
        type="button"
        data-no-press=""
        initial={reduced ? false : { opacity: 0, y: 8 }}
        animate={{ opacity: 1, y: 0 }}
        whileHover={!reduced ? { y: -2 } : undefined}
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
      initial={reduced ? false : { opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      className={shellClass}
    >
      {body}
    </motion.div>
  );
});
