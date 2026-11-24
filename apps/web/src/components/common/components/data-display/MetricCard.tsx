import React from "react";
import type { LucideIcon } from "lucide-react";
import { cn } from "../../utils/cn";

export interface MetricCardProps {
  label: string;
  value: string | number;
  icon?: LucideIcon;
  trend?: "up" | "down" | "neutral";
  trendValue?: string;
  description?: string;
  className?: string;
}

export function MetricCard({ label, value, icon: Icon, trend, trendValue, description, className }: MetricCardProps) {
  return (
    <div className={cn("rounded-lg border border-stone-200 bg-white p-4", className)}>
      <div className="flex items-center justify-between gap-3">
        <p className="text-xs font-medium text-stone-500">{label}</p>
        {Icon && <Icon className="h-4 w-4 text-emerald-700" aria-hidden />}
      </div>
      <div className="mt-2 flex items-baseline gap-2">
        <p className="text-2xl font-semibold tracking-tight text-stone-900 tabular-nums">{value}</p>
        {trend && trendValue && (
          <span className={cn("text-xs font-medium", trend === "up" ? "text-emerald-700" : trend === "down" ? "text-rose-700" : "text-stone-500")}>
            {trend === "up" ? "↑" : trend === "down" ? "↓" : "→"} {trendValue}
          </span>
        )}
      </div>
      {description && <p className="mt-1 text-xs text-stone-500">{description}</p>}
    </div>
  );
}
