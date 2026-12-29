"use client";

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import { useEmbeddedSurface } from "@/components/shared/card-context";
import { cn } from "@/shared/utils/cn";

// ---------- ChartCard ----------

export interface ChartCardProps {
  title: string;
  subtitle?: string;
  /** Optional leading icon (ERP card heading pattern). */
  icon?: LucideIcon;
  /** Tint applied to the leading icon, e.g. "text-primary". */
  iconClassName?: string;
  action?: ReactNode;
  /** Export affordance rendered beside `action` in the header (A3 slot; E3 fills it). */
  exportSlot?: ReactNode;
  /** Optional footer rendered below the fixed-height plot box (e.g., long legends). */
  footer?: ReactNode;
  children: ReactNode;
  className?: string;
  height?: number;
  /** Heading tag used for the card title (default `h3`). */
  headingLevel?: "h2" | "h3";
  /** Suppresses outer card border/shadow when inside another card frame. */
  embedded?: boolean;
  "aria-label"?: string;
}

export function ChartCard({
  title,
  subtitle,
  icon: Icon,
  iconClassName,
  action,
  exportSlot,
  footer,
  children,
  className,
  height = 260,
  headingLevel = "h3",
  embedded,
  "aria-label": ariaLabel,
}: ChartCardProps) {
  const inPlacement = useEmbeddedSurface();
  const isEmbedded = embedded ?? inPlacement;
  const Heading = headingLevel;
  // Every chart card is a named region; callers can supply a richer sentence,
  // but a missing aria-label can never leave the card unnamed (#37).
  const resolvedLabel = ariaLabel ?? (subtitle ? `${title} — ${subtitle}` : title);
  return (
    <Card
      role="region"
      aria-label={resolvedLabel}
      className={cn(
        "gap-0 rounded-xl border-border/75 p-5 shadow-card sm:p-6",
        isEmbedded && "border-0 bg-transparent p-0 shadow-none",
        className,
      )}
    >
      <CardHeader className="flex flex-row items-start justify-between gap-3 space-y-0 px-0 pb-4">
        <div className="min-w-0">
          <Heading className="flex items-center gap-3 break-words text-base font-semibold leading-tight tracking-tight">
            {Icon ? (
              <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-border/70 bg-muted/60 shadow-xs">
                <Icon className={cn("h-4 w-4", iconClassName)} aria-hidden="true" />
              </span>
            ) : null}
            <span className="min-w-0">{title}</span>
          </Heading>
          {subtitle && <p className="mt-1 break-words text-sm text-muted-foreground">{subtitle}</p>}
        </div>
        {(action || exportSlot) && (
          <div className="flex shrink-0 items-center gap-2">
            {action}
            {exportSlot}
          </div>
        )}
      </CardHeader>
      <CardContent className="px-0">
        <div style={{ height }} className="mt-2">
          {children}
        </div>
        {footer && <div className="mt-3">{footer}</div>}
      </CardContent>
    </Card>
  );
}
