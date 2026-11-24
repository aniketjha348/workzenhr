import React from "react";
import type { LucideIcon } from "lucide-react";
import { cn } from "../../utils/cn";

export function QuickActionCard({
  title,
  description,
  icon: Icon,
  onClick,
  className,
}: {
  title: string;
  description?: string;
  icon: LucideIcon;
  onClick: () => void;
  className?: string;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={cn(
        "flex flex-col items-start gap-2 rounded-lg border border-stone-200 bg-white p-5 text-left transition-colors hover:border-emerald-300 hover:bg-emerald-50/30 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600",
        className
      )}
    >
      <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700">
        <Icon className="h-4 w-4" aria-hidden />
      </span>
      <span className="text-sm font-semibold text-stone-900">{title}</span>
      {description && <span className="text-xs text-stone-500">{description}</span>}
    </button>
  );
}
