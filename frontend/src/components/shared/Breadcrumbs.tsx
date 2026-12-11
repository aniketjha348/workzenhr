"use client";

import { ChevronRight, Home } from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { cn } from "@/shared/utils/cn";

// ---------- Breadcrumbs ----------

export interface Crumb {
  label: string;
  /** Where this crumb navigates. The last crumb is usually omitted. */
  to?: string;
}

/**
 * Chevron-separated trail. The final crumb is rendered as plain text with
 * aria-current — it represents the page you are already on — so the
 * component never produces a self-link. The Home glyph is a jump back to the
 * workspace root and is omitted on that root itself.
 */
export function Breadcrumbs({
  items,
  homeTo = "/app/dashboard",
  className,
}: {
  items: Crumb[];
  homeTo?: string | null;
  className?: string;
}) {
  return (
    <nav aria-label="Breadcrumb" className={cn("min-w-0", className)}>
      <ol className="flex items-center gap-1.5 text-2xs text-muted-foreground">
        {homeTo && (
          <li className="flex items-center">
            <Link
              to={homeTo}
              className="flex h-5 w-5 items-center justify-center rounded text-muted-foreground transition-colors hover:bg-accent hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/60"
              aria-label="Home"
            >
              <Home className="h-3.5 w-3.5" aria-hidden="true" />
            </Link>
            {items.length > 0 && <ChevronRight className="mx-1 h-3 w-3 shrink-0 text-muted-foreground/50" aria-hidden="true" />}
          </li>
        )}
        {items.map((item, i) => {
          const last = i === items.length - 1;
          return (
            <li key={`${item.label}-${i}`} className="flex min-w-0 items-center">
              {last || !item.to ? (
                <span
                  aria-current={last ? "page" : undefined}
                  className={cn("truncate", last ? "font-medium text-foreground" : "text-muted-foreground")}
                >
                  {item.label}
                </span>
              ) : (
                <Link
                  to={item.to}
                  className="truncate rounded-sm transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/60"
                >
                  {item.label}
                </Link>
              )}
              {!last && <ChevronRight className="mx-1 h-3 w-3 shrink-0 text-muted-foreground/50" aria-hidden="true" />}
            </li>
          );
        })}
      </ol>
    </nav>
  );
}
