"use client";

import type { ReactNode } from "react";
import { Inbox, type LucideIcon } from "lucide-react";
import { cn } from "@/shared/utils/cn";

// ---------- EmptyState ----------

export type EmptyStateHeadingLevel = 2 | 3 | 4;

export function EmptyState({
  icon: Icon = Inbox,
  title,
  description,
  action,
  className,
  headingLevel = 3,
  live = "polite",
}: {
  icon?: LucideIcon;
  title: string;
  description?: string;
  action?: ReactNode;
  className?: string;
  /** Heading rank in the surrounding outline. Defaults to h3 (existing behaviour). */
  headingLevel?: EmptyStateHeadingLevel;
  /**
   * Live-region semantics: "polite" = role=status (default), "assertive" = role=alert,
   * "off" = no live role (use when a wrapper already owns the announcement, e.g. an alert).
   */
  live?: "polite" | "assertive" | "off";
}) {
  const Heading = `h${headingLevel}` as "h2" | "h3" | "h4";
  const role = live === "off" ? undefined : live === "assertive" ? "alert" : "status";
  return (
    <div role={role} className={cn("flex flex-col items-center justify-center px-5 py-9 text-center", className)}>
      <div className="flex h-11 w-11 items-center justify-center rounded-lg bg-primary/10 text-primary-strong ring-1 ring-inset ring-primary/15">
        <Icon className="h-5.5 w-5.5" aria-hidden="true" />
      </div>
      <Heading className="mt-3.5 text-balance text-base font-semibold tracking-tight text-foreground">{title}</Heading>
      {description && <p className="mt-1.5 max-w-sm text-pretty text-compact leading-relaxed text-muted-foreground">{description}</p>}
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}

/** Bordered variant for standalone use (outside a table/card). */
export function EmptyStateFrame(props: Parameters<typeof EmptyState>[0]) {
  return <EmptyState {...props} className={cn("rounded-lg border-2 border-dashed border-border/60 bg-muted/20", props.className)} />;
}
