"use client";

// QuickActionsWidget (Task C3): props-fed action tiles.
// `actions[]` is `{label, icon?, onSelect}` per the brief, extended
// with `href` (renders a link) and `permission` (C1 QuickActionItem
// catalog key): permission-gated actions are filtered with the
// existing hasPerm model (src/shared/permissions) — "*" satisfies
// every gate, an omitted/empty grants list hides gated actions, and
// ungated actions always show. Filtering is UX only; the server
// remains authoritative. The caller owns navigation/handlers.
//
// Rendering: erp-ui-kit QuickActionCard tiles (tinted icon chip, hover
// lift) in a responsive grid; every action keeps its accessible name
// (label) and role (button/link) so the existing tests and screen
// readers are unaffected.

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import { QuickActionCard } from "@/components/shared/QuickActionCard";
import { hasPerm } from "@/shared/permissions/permissions";
import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";
import { safeWidgetHref } from "./widget-utils";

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
  const filteredOutByPermission =
    actions.length > 0 && visible.length === 0 && empty !== true;
  const isEmpty = empty === true || visible.length === 0;
  const showState = hasWidgetState({ loading, error, empty: isEmpty });
  const resolvedEmptyTitle =
    emptyTitle ?? (filteredOutByPermission ? "No permitted actions" : undefined);
  const resolvedEmptyDescription =
    emptyDescription ??
    (filteredOutByPermission
      ? "Contact your administrator if you need access to these quick actions."
      : undefined);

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
          emptyTitle={resolvedEmptyTitle}
          emptyDescription={resolvedEmptyDescription}
        />
      ) : (
        <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 [@container(wide)]:grid-cols-4">
          {visible.map((item, index) => {
            const key = item.id ?? `${index}-${item.label}`;
            const href = safeWidgetHref(item.href);
            return (
              <QuickActionCard
                key={key}
                label={item.label}
                icon={item.icon}
                href={href ?? undefined}
                disabled={item.disabled}
                onClick={item.onSelect}
              />
            );
          })}
        </div>
      )}
    </WidgetShell>
  );
}
