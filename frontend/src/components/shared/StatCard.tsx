"use client";

import { memo, type ReactNode } from "react";
import type { LucideIcon } from "lucide-react";
import { useEmbeddedSurface } from "@/components/shared/card-context";
import { cn } from "@/shared/utils/cn";

// ---------- StatCard ----------

export interface StatCardProps {
  label: string;
  value: ReactNode;
  hint?: ReactNode;
  icon?: LucideIcon;
  /** Overrides the icon chip's colour; superseded by `tone` when both are set. */
  iconClassName?: string;
  /** Small trend chip rendered next to the value, e.g. "+12%". */
  trend?: ReactNode;
  tone?: "default" | "success" | "warning" | "info" | "danger";
  className?: string;
  onClick?: () => void;
  /** Extra content below the hint (A3) — e.g. a meter or secondary meta line. */
  footer?: ReactNode;
  /** Suppresses outer card border/shadow when inside another card frame. */
  embedded?: boolean;
}

const TONE_ICON: Record<NonNullable<StatCardProps["tone"]>, string> = {
  default: "bg-muted/60 text-muted-foreground",
  success: "bg-success-subtle text-success",
  warning: "bg-warning-subtle text-warning-foreground dark:text-warning",
  info: "bg-info-subtle text-info",
  danger: "bg-danger-subtle text-danger",
};

// memo: all props are primitives/module-stable refs (icon is a Lucide import),
// so shallow compare is safe with zero caller changes.
export const StatCard = memo(function StatCard({
  label,
  value,
  hint,
  icon: Icon,
  iconClassName,
  trend,
  tone = "default",
  className,
  onClick,
  footer,
  embedded,
}: StatCardProps) {
  const inPlacement = useEmbeddedSurface();
  const isEmbedded = embedded ?? inPlacement;
  const body = (
    <div className="flex h-full flex-col gap-1.5 p-5">
      <div className="flex items-start justify-between gap-3">
        <p className="min-w-0 truncate text-xs font-medium text-muted-foreground">{label}</p>
        {Icon && (
          <span className={cn("flex h-8 w-8 shrink-0 items-center justify-center rounded-md shadow-2xs ring-1 ring-inset ring-black/[0.04] dark:ring-white/[0.06]", !iconClassName && TONE_ICON[tone], iconClassName)}>
            <Icon className="h-4 w-4" aria-hidden="true" />
          </span>
        )}
      </div>
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <p className="font-display text-2xl font-semibold leading-8 tracking-tight tabular-nums">{value}</p>
        {trend}
      </div>
      {hint && <p className="mt-auto truncate text-xs text-muted-foreground">{hint}</p>}
      {footer && <div className={cn("text-xs text-muted-foreground", !hint && "mt-auto")}>{footer}</div>}
    </div>
  );

  const shell = cn(
    "w-full text-card-foreground",
    !isEmbedded && "rounded-lg border bg-card shadow-card",
    onClick && "cursor-pointer text-left transition-[border-color,box-shadow,transform] duration-(--motion-duration-fast) ease-(--motion-ease-standard) hover:border-primary/35 hover:shadow-pop hover:-translate-y-0.5 focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50",
    className,
  );

  return onClick ? (
    <button type="button" data-no-press="" onClick={onClick} className={shell}>
      {body}
    </button>
  ) : (
    <div className={shell}>{body}</div>
  );
});
