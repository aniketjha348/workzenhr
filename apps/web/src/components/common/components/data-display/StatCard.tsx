import React from "react";
import type { LucideIcon } from "lucide-react";
import { cn } from "../../utils/cn";

export interface StatCardProps {
  label: string;
  value: string | number;
  sub?: React.ReactNode;
  icon?: LucideIcon;
  tone?: "default" | "positive" | "warning" | "danger";
  onClick?: () => void;
  className?: string;
}

const tones = {
  default: "bg-stone-100 text-stone-600",
  positive: "bg-emerald-50 text-emerald-700",
  warning: "bg-amber-50 text-amber-700",
  danger: "bg-rose-50 text-rose-700",
};

export function StatCard({ label, value, sub, icon: Icon, tone = "default", onClick, className }: StatCardProps) {
  const content = (
    <div className={cn("flex items-start justify-between gap-3 p-4 sm:p-5", className)}>
      <div className="min-w-0">
        <p className="text-[13px] font-medium text-stone-500">{label}</p>
        <p className="mt-1.5 text-2xl font-semibold tracking-tight text-stone-900 tabular-nums">{value}</p>
        {sub && <p className="mt-1 text-xs text-stone-500">{sub}</p>}
      </div>
      {Icon && (
        <span className={cn("flex h-9 w-9 shrink-0 items-center justify-center rounded-lg", tones[tone])}>
          <Icon className="h-4 w-4" aria-hidden />
        </span>
      )}
    </div>
  );

  if (onClick) {
    return (
      <button type="button" onClick={onClick} className="w-full rounded-lg border border-stone-200 bg-white text-left shadow-none transition-colors hover:border-stone-300 hover:bg-stone-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
        {content}
      </button>
    );
  }
  return <div className="rounded-lg border border-stone-200 bg-white shadow-none">{content}</div>;
}
