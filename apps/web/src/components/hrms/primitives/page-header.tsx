"use client"
// Page header with semantic breadcrumbs — moved from primitives.tsx.
import type { ReactNode } from "react"

export function PageHeader({ title, description, breadcrumbs, actions }: { title: string; description?: string; breadcrumbs?: string[]; actions?: ReactNode }) {
  return (
    <div className="flex flex-col gap-3 pb-5 sm:flex-row sm:items-start sm:justify-between">
      <div className="min-w-0">
        {breadcrumbs && breadcrumbs.length > 0 && (
          <nav aria-label="Breadcrumb" className="mb-1.5">
            <ol className="flex flex-wrap items-center gap-1 text-[11px] font-medium uppercase tracking-[0.1em] text-muted-foreground">
              {breadcrumbs.map((b, i) => {
                const isLast = i === breadcrumbs.length - 1
                return (
                  <li key={`${b}-${i}`} className="flex items-center gap-1">
                    {i > 0 && <span aria-hidden="true" className="text-stone-300 dark:text-stone-600">/</span>}
                    <span aria-current={isLast ? "page" : undefined} className={isLast ? "font-medium text-foreground" : undefined}>{b}</span>
                  </li>
                )
              })}
            </ol>
          </nav>
        )}
        <h1 className="text-balance text-[22px] font-semibold tracking-[-0.02em] text-foreground">{title}</h1>
        {description && <p className="mt-1 text-[13px] text-muted-foreground">{description}</p>}
      </div>
      {actions && <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>}
    </div>
  )
}
