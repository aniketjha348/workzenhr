"use client";

// QuickActionsWidget (Task C3): props-fed action buttons.
// `actions[]` is `{label, icon?, onSelect}` per the brief, extended
// with `href` (renders a link) and `permission` (C1 QuickActionItem
// catalog key): permission-gated actions are filtered with the
// existing hasPerm model (src/shared/permissions) — "*" satisfies
// every gate, an omitted/empty grants list hides gated actions, and
// ungated actions always show. Filtering is UX only; the server
// remains authoritative. The caller owns navigation/handlers.

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import { Button } from "@/components/ui/button";
import { hasPerm } from "@/shared/permissions/permissions";
import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";

export interface QuickAction {
  id?: string;
  label: string;
  icon?: LucideIcon;
  onSelect?: () => void;
  href?: string;
  disabled?: boolean;
  /** Catalog permission key (hasPerm); hide when not held. */
  permission?: string;
}

export interface QuickActionsWidgetProps extends WidgetStateProps {
  title: string;
  icon?: LucideIcon;
  subtitle?: string;
  action?: ReactNode;
  exportSlot?: ReactNode;
  actions: readonly QuickAction[];
  /** User grants for permission gating (see module header). */
  permissions?: string[] | null;
  gridConfig?: WidgetGridConfig;
  className?: string;
}

export function QuickActionsWidget({
  title,
  icon,
  subtitle,
  action,
  exportSlot,
  actions,
  permissions,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: QuickActionsWidgetProps) {
  const visible = actions.filter(
    (a) => !a.permission || hasPerm(permissions, a.permission),
  );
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
        <div className="flex flex-wrap gap-2">
          {visible.map((item, index) => {
            const ActionIcon = item.icon;
            const content = (
              <>
                {ActionIcon ? <ActionIcon aria-hidden="true" /> : null}
                {item.label}
              </>
            );
            const key = item.id ?? `${index}-${item.label}`;
            if (item.href && !item.disabled) {
              return (
                <Button key={key} asChild variant="outline">
                  <a href={item.href} onClick={item.onSelect}>
                    {content}
                  </a>
                </Button>
              );
            }
            return (
              <Button
                key={key}
                type="button"
                variant="outline"
                disabled={item.disabled}
                onClick={item.onSelect}
              >
                {content}
              </Button>
            );
          })}
        </div>
      )}
    </WidgetShell>
  );
}
