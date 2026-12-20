"use client";

import type { ReactNode } from "react";
import { ChevronLeft } from "lucide-react";
import { navigate } from "@/components/layout/router.client";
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
  className,
}: {
  title: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  /** Plain back link used when there is no breadcrumb trail. */
  backTo?: string;
  /** Full trail (home is implicit). Suppresses `backTo` when present. */
  breadcrumbs?: Crumb[];
  className?: string;
}) {
  const hasTrail = Array.isArray(breadcrumbs) && breadcrumbs.length > 0;
  return (
    <header className={cn("flex flex-col gap-4 border-b border-border pb-5", className)}>
      {hasTrail ? (
        <Breadcrumbs items={breadcrumbs} />
      ) : (
        backTo && (
          <button
            type="button"
            onClick={() => navigate(backTo)}
            className="-mb-1 -ml-1.5 inline-flex min-h-6 w-fit items-center gap-1 rounded-md px-1.5 py-0.5 text-xs font-medium text-muted-foreground transition-colors hover:bg-muted/60 hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/60"
          >
            <ChevronLeft className="h-3.5 w-3.5" aria-hidden="true" /> Back
          </button>
        )
      )}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="min-w-0 space-y-1.5">
          <h1 className="text-title text-balance font-semibold tracking-tight break-words">{title}</h1>
          {description && <p className="max-w-3xl text-pretty text-sm leading-6 text-muted-foreground">{description}</p>}
        </div>
        {actions && <div className="flex w-full flex-wrap items-center gap-2 sm:w-auto sm:shrink-0 sm:justify-end">{actions}</div>}
      </div>
    </header>
  );
}
