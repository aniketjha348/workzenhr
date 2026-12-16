"use client";

// DrillDownModal (Task C5, ruling P11): context-preserving drill-down
// from a dashboard widget (KPI click etc.) built on the existing
// audited ui/dialog (Radix). Controlled surface per brief —
// {open, onOpenChange, title, children, fullReportHref?} plus two
// additive options: `parentLabel`/`subtitle` for the breadcrumb-ish
// title stack, and an optional `trigger` slot so callers can use the
// Radix trigger (focus then returns to it on close by Radix default).
//
// Behaviour (all Radix/dialog defaults, inherited not reimplemented):
// - Esc closes; overlay click closes; the built-in X close button
//   closes — each fires onOpenChange(false).
// - Focus is trapped inside while open and returns to the trigger
//   (or the previously focused element) on close.
// - "View full report" appears only when `fullReportHref` is given,
//   as a Button-asChild link-button using the app router's <Link>
//   (layout/router.client); clicking it closes the modal and
//   navigates with the caller-preserved context in the href itself.
// - Mobile: full-screen sheet (max-sm inset-0 / h-dvh / no rounding)
//   via responsive overrides on DialogContent; desktop: centered,
//   wide (sm:max-w-3xl) so charts/tables have room.
//
// URL state — deliberately SKIPPED here (brief YAGNI clause): the
// existing use-url-state.client hooks (useUrlBool/useUrlString/...) are
// trivially reusable, but they are PAGE-level: the param name belongs
// to the mounting page's widget identity, and this generic controlled
// modal must not guess it or fight the caller's open state. The page
// (DashboardPage/F) can sync `drill=<widgetId>` around this component
// with useUrlString in a few lines when it wires the seam; baking it
// in here would couple every future drill-down to one param scheme.

import type { ReactNode } from "react";
import { ArrowRight } from "lucide-react";

import { Link } from "@/components/layout/router.client";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@/components/ui/dialog";
import { cn } from "@/shared/utils/cn";

export interface DrillDownModalProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Parent widget title — the drill-down's headline. */
  title: string;
  /** Breadcrumb parent shown above the title. Default "Dashboard". */
  parentLabel?: string;
  /** Secondary line under the title (e.g. the preserved time range). */
  subtitle?: string;
  children: ReactNode;
  /** When given, renders the "View full report" link-button. */
  fullReportHref?: string;
  /** Optional Radix trigger element (focus returns to it on close). */
  trigger?: ReactNode;
  className?: string;
}

export function DrillDownModal({
  open,
  onOpenChange,
  title,
  parentLabel = "Dashboard",
  subtitle,
  children,
  fullReportHref,
  trigger,
  className,
}: DrillDownModalProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      {trigger ? <DialogTrigger asChild>{trigger}</DialogTrigger> : null}
      <DialogContent
        className={cn(
          // Mobile full-screen; desktop wide + centered (base dialog
          // classes already center it — max-sm:* overrides only below sm).
          "max-sm:inset-0 max-sm:h-dvh max-sm:max-h-none max-sm:w-full max-sm:max-w-none max-sm:translate-x-0 max-sm:translate-y-0 max-sm:rounded-none max-sm:border-0 sm:max-w-3xl",
          className,
        )}
      >
        <DialogHeader>
          <p className="text-muted-foreground text-xs font-medium tracking-wide">
            {parentLabel}
          </p>
          <DialogTitle>{title}</DialogTitle>
          {subtitle ? (
            <DialogDescription>{subtitle}</DialogDescription>
          ) : (
            // Radix a11y: a description must exist; keep it screen-reader
            // only when the caller supplies no subtitle.
            <DialogDescription className="sr-only">
              {title} details
            </DialogDescription>
          )}
        </DialogHeader>

        <div className="min-h-0">{children}</div>

        {fullReportHref ? (
          <DialogFooter>
            <Button asChild variant="outline">
              <Link
                to={fullReportHref}
                onClick={() => onOpenChange(false)}
              >
                View full report
                <ArrowRight aria-hidden="true" />
              </Link>
            </Button>
          </DialogFooter>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}
