"use client";

// ERP ModuleDashboardCard (ported from @erp/common): module navigation tile
// with icon chip, badge, description, optional stat line and hover lift.

import { memo, type ReactNode } from "react";
import { motion, useReducedMotion } from "framer-motion";
import { ArrowUpRight, ChevronRight, type LucideIcon } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export interface ModuleDashboardCardProps {
  title: string;
  description: string;
  icon: LucideIcon;
  onClick?: () => void;
  color?: string;
  bgColor?: string;
  gradient?: string;
  borderColor?: string;
  badge?: ReactNode;
  stats?: { label: string; value: string | number };
  className?: string;
}

export const ModuleDashboardCard = memo(function ModuleDashboardCard({
  title,
  description,
  icon: Icon,
  onClick,
  color = "text-primary-strong",
  bgColor = "bg-primary/10",
  gradient = "from-primary/10 to-transparent",
  borderColor = "border-primary/20",
  badge,
  stats,
  className,
}: ModuleDashboardCardProps) {
  const reduced = useReducedMotion();
  return (
    <motion.div
      initial={reduced ? false : { opacity: 0, y: 10 }}
      animate={{ opacity: 1, y: 0 }}
      whileHover={reduced || !onClick ? undefined : { y: -4, scale: 1.01 }}
      transition={{ duration: 0.2 }}
    >
      <div
        onClick={onClick}
        role={onClick ? "button" : undefined}
        tabIndex={onClick ? 0 : undefined}
        onKeyDown={
          onClick
            ? (e) => {
                if (e.key === "Enter" || e.key === " ") {
                  e.preventDefault();
                  onClick();
                }
              }
            : undefined
        }
        className={cn(
          "group rounded-lg border bg-gradient-to-br p-5 transition-[color,background-color,border-color,box-shadow,transform] duration-300 focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50",
          onClick && "cursor-pointer hover:shadow-pop",
          gradient,
          borderColor,
          className
        )}
      >
        <div className="mb-4 flex items-start justify-between">
          <motion.div
            className={cn("flex h-12 w-12 items-center justify-center rounded-lg", bgColor)}
            whileHover={reduced || !onClick ? undefined : { rotate: 8, scale: 1.05 }}
            transition={{ type: "spring", stiffness: 300 }}
          >
            <Icon className={cn("h-6 w-6", color)} aria-hidden="true" />
          </motion.div>
          {badge && <div>{badge}</div>}
        </div>

        <h4 className="text-base font-semibold text-foreground transition-colors group-hover:text-primary-strong">
          {title}
        </h4>
        <p className="mt-1.5 line-clamp-2 text-sm text-muted-foreground">{description}</p>

        {stats && (
          <div className="mt-4 border-t border-border/50 pt-3">
            <div className="flex items-center justify-between">
              <span className="text-xs text-muted-foreground">{stats.label}</span>
              <span className="text-sm font-semibold text-foreground">{stats.value}</span>
            </div>
          </div>
        )}

        {onClick && (
          <div className="mt-4 flex items-center justify-between text-xs text-muted-foreground">
            <span className="flex items-center transition-colors group-hover:text-primary-strong">
              Open dashboard
              <ChevronRight className="ml-1 h-3.5 w-3.5 transition-transform group-hover:translate-x-1" aria-hidden="true" />
            </span>
            <ArrowUpRight className="h-3.5 w-3.5 opacity-0 transition-opacity group-hover:opacity-100" aria-hidden="true" />
          </div>
        )}
      </div>
    </motion.div>
  );
});
