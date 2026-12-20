"use client";

import type { ReactNode } from "react";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import { useEmbeddedSurface } from "@/components/shared/card-context";
import { cn } from "@/shared/utils/cn";

// ---------- ChartCard ----------

export interface ChartCardProps {
  title: string;
  subtitle?: string;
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
      className={cn(isEmbedded && "border-0 bg-transparent shadow-none", className)}
    >
      <CardHeader className="flex flex-row items-start justify-between gap-3 space-y-0 pb-3">
        <div className="min-w-0">
          <Heading className="break-words text-sm font-semibold leading-tight tracking-tight">{title}</Heading>
          {subtitle && <p className="mt-1.5 break-words text-xs text-muted-foreground">{subtitle}</p>}
        </div>
        {(action || exportSlot) && (
          <div className="flex shrink-0 items-center gap-2">
            {action}
            {exportSlot}
          </div>
        )}
      </CardHeader>
      <CardContent>
        <div style={{ height }} className="mt-1">
          {children}
        </div>
        {footer && <div className="mt-3">{footer}</div>}
      </CardContent>
    </Card>
  );
}
