"use client";

import type { ReactNode } from "react";
import { ChevronLeft, type LucideIcon } from "lucide-react";
import { navigate } from "@/components/layout/router.client";
import { FadeIn } from "@/components/shared/Motion";
import { cn } from "@/shared/utils/cn";
import { Breadcrumbs, type Crumb } from "./Breadcrumbs";

// ---------- PageHeader ----------
//
// The one header every module page uses: an optional breadcrumb trail, an
// h1 on the title step of the type scale, a muted description and a
// right-aligned action cluster that wraps cleanly on phones.

export function PageHeader({
  title,
  description,
  actions,
  backTo,
  breadcrumbs,
  icon: Icon,
  iconClassName,
  animate = true,
  className,
}: {
  title: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  /** Plain back link used when there is no breadcrumb trail. */
  backTo?: string;
  /** Full trail (home is implicit). Suppresses `backTo` when present. */
  breadcrumbs?: Crumb[];
  /** Optional leading icon chip (erp-kit PageHeader pattern). */
  icon?: LucideIcon;
  /** Overrides the icon chip tint (defaults to brand-primary tint). */
  iconClassName?: string;
  /**
   * Fade/rise entrance on mount. Reduced-motion safe. Defaults ON: every
   * module page shares one entrance language; pass `animate={false}` to
   * opt out (e.g. detail headers that re-render on every record switch).
   */
  animate?: boolean;
  className?: string;
}) {
  const hasTrail = Array.isArray(breadcrumbs) && breadcrumbs.length > 0;
  const header = (
    <header className={cn("flex flex-col gap-4 border-b border-border/70 pb-5 sm:pb-6", className)}>
      {hasTrail ? (
        <Breadcrumbs items={breadcrumbs} />
      ) : (
        backTo && (
          <button
            type="button"
            onClick={() => navigate(backTo)}
            className="-mb-1 -ml-1.5 inline-flex min-h-6 w-fit max-sm:min-h-11 items-center gap-1 rounded-md px-1.5 py-0.5 text-xs font-medium text-muted-foreground transition-colors hover:bg-muted/60 hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/60"
          >
            <ChevronLeft className="h-3.5 w-3.5" aria-hidden="true" /> Back
          </button>
        )
      )}
      <div className="flex flex-col gap-2.5 sm:flex-row sm:items-start sm:justify-between">
        <div className="flex min-w-0 items-start gap-3">
          {Icon && (
            <span
              aria-hidden="true"
              className={cn(
                "flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl bg-gradient-to-br from-primary/15 via-primary/10 to-chart-5/10 text-primary-strong shadow-xs ring-1 ring-inset ring-primary/10",
                iconClassName,
              )}
            >
              <Icon className="h-5 w-5" />
            </span>
          )}
          <div className="min-w-0 space-y-1">
            <h1 className="text-2xl leading-tight text-balance font-semibold tracking-[-0.035em] break-words sm:text-[1.75rem]">{title}</h1>
            {description && <p className="max-w-3xl text-pretty text-sm leading-6 text-muted-foreground">{description}</p>}
          </div>
        </div>
        {actions && <div className="flex w-full flex-wrap items-center gap-2 sm:w-auto sm:shrink-0 sm:justify-end sm:pt-0.5">{actions}</div>}
      </div>
    </header>
  );
  return animate ? <FadeIn y={6} duration={0.3}>{header}</FadeIn> : header;
}
