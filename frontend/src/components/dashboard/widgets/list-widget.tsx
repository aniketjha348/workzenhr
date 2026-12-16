"use client";

// ListWidget (Task C3): a simple CAPPED list in the widget shell.
// Deliberately not virtualized/infinite (brief YAGNI): the caller
// passes the items to show and `maxItems` caps rendering — fetch more
// server-side and pass a new slice rather than scrolling forever.
// Item actions: `href` renders a link, `onSelect` (item-level or
// widget-level `onItemSelect`) renders a button row, otherwise the
// row is static text. Config mirrors C1 ListWidgetConfig naming
// (pageSize accepted as an alias for the cap).

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import { Link } from "@/components/layout/router.client";
import { cn } from "@/shared/utils/cn";
import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";
import { safeWidgetHref } from "./widget-utils";

export interface ListWidgetItem {
  id?: string;
  title: string;
  subtitle?: string;
  icon?: LucideIcon;
  href?: string;
  onSelect?: () => void;
  /** Trailing per-item action node (e.g. a menu button). */
  action?: ReactNode;
}

export interface ListWidgetProps extends WidgetStateProps {
  title: string;
  icon?: LucideIcon;
  subtitle?: string;
  action?: ReactNode;
  exportSlot?: ReactNode;
  items: readonly ListWidgetItem[];
  /** Render cap. Default 10. Non-finite/negative falls back to 10. */
  maxItems?: number;
  /** C1 ListWidgetConfig.pageSize alias for the cap. */
  pageSize?: number;
  /** Fires for items without their own onSelect/href. */
  onItemSelect?: (item: ListWidgetItem) => void;
  gridConfig?: WidgetGridConfig;
  className?: string;
}

const DEFAULT_MAX_ITEMS = 10;

function resolveCap(maxItems: number | undefined, pageSize: number | undefined): number {
  const cap = maxItems ?? pageSize ?? DEFAULT_MAX_ITEMS;
  return Number.isFinite(cap) && cap >= 0 ? Math.floor(cap) : DEFAULT_MAX_ITEMS;
}

// The clickable main content of a row. It is a SIBLING of the per-item
// action node inside a flex row container — never its parent — so an
// interactive action can never nest inside (or trigger) the row's
// <a>/<button> (fix round 1, I1: interactive-in-interactive).
const ROW_CLASS =
  "flex min-w-0 flex-1 items-center gap-3 rounded-md px-2 py-2 text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring";

export function ListWidget({
  title,
  icon,
  subtitle,
  action,
  exportSlot,
  items,
  maxItems,
  pageSize,
  onItemSelect,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: ListWidgetProps) {
  const visible = items.slice(0, resolveCap(maxItems, pageSize));
  const isEmpty = empty === true || visible.length === 0;
  const showState = hasWidgetState({ loading, error, empty: isEmpty });

  return (
    <WidgetShell
      title={title}
      icon={icon}
      subtitle={subtitle}
      action={action}
      exportSlot={exportSlot}
      gridConfig={gridConfig}
      fallbackMinRows={3}
      className={className}
    >
      {showState ? (
        <WidgetStateView
          title={title}
          loading={loading}
          error={error}
          onRetry={onRetry}
          empty={isEmpty}
          emptyTitle={emptyTitle}
          emptyDescription={emptyDescription}
        />
      ) : (
        <ul className="min-h-0 flex-1 space-y-0.5 overflow-y-auto">
          {visible.map((item, index) => {
            const ItemIcon = item.icon;
            const body = (
              <>
                {ItemIcon ? (
                  <ItemIcon aria-hidden="true" className="text-muted-foreground size-4 shrink-0" />
                ) : null}
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium">{item.title}</span>
                  {item.subtitle ? (
                    <span className="text-muted-foreground block truncate text-xs">
                      {item.subtitle}
                    </span>
                  ) : null}
                </span>
              </>
            );
            const key = item.id ?? `${index}-${item.title}`;
            const select = item.onSelect ?? (onItemSelect ? () => onItemSelect(item) : undefined);
            const href = safeWidgetHref(item.href);
            const main = href ? (
              href.startsWith("/") ? (
                <Link to={href} aria-label={item.title} className={cn(ROW_CLASS, "hover:bg-muted/60")}>
                  {body}
                </Link>
              ) : (
                <a href={href} target="_blank" rel="noopener noreferrer" aria-label={item.title} className={cn(ROW_CLASS, "hover:bg-muted/60")}>
                  {body}
                </a>
              )
            ) : select ? (
              <button
                type="button"
                onClick={select}
                aria-label={item.title}
                className={cn(ROW_CLASS, "cursor-pointer hover:bg-muted/60")}
              >
                {body}
              </button>
            ) : (
              <div className={ROW_CLASS}>{body}</div>
            );
            return (
              <li key={key}>
                <div className="flex items-center gap-1">
                  {main}
                  {item.action ? (
                    <div
                      data-slot="list-item-action"
                      className="shrink-0"
                      onClick={(e) => e.stopPropagation()}
                    >
                      {item.action}
                    </div>
                  ) : null}
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </WidgetShell>
  );
}
