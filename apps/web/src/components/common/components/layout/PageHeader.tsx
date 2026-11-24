import React from "react";
import type { LucideIcon } from "lucide-react";
import { cn } from "../../utils/cn";

export interface PageHeaderProps {
  icon?: LucideIcon;
  title: string;
  description?: string;
  breadcrumbs?: string[];
  actions?: React.ReactNode;
  className?: string;
}

export function PageHeader({ icon: Icon, title, description, breadcrumbs, actions, className }: PageHeaderProps) {
  return (
    <div className={cn("flex flex-col gap-3 pb-5 sm:flex-row sm:items-start sm:justify-between", className)}>
      <div className="min-w-0">
        {breadcrumbs && (
          <nav aria-label="Breadcrumb" className="mb-1.5 flex items-center gap-1 text-xs text-stone-500">
            {breadcrumbs.map((b, i) => (
              <span key={i} className="flex items-center gap-1">
                {i > 0 && <span className="text-stone-300">/</span>}
                <span>{b}</span>
              </span>
            ))}
          </nav>
        )}
        <div className="flex items-center gap-3">
          {Icon && (
            <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
              <Icon className="h-5 w-5" aria-hidden />
            </span>
          )}
          <h1 className="text-xl font-semibold tracking-tight text-stone-900">{title}</h1>
        </div>
        {description && <p className="mt-1 text-sm text-stone-500">{description}</p>}
      </div>
      {actions && <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}
