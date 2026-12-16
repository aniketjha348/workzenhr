"use client";

// CustomWidget (Task C3): tenant-defined widget CONTENT supplied by
// the caller as React children, framed by the shared shell (title/
// icon/actions + loading/empty/error states exactly like the built-in
// widgets). Children-only by deliberate C3 scope: NO iframe and NO
// HTML sandbox rendering — a `url` in C1 CustomWidgetConfig is NOT
// rendered here; sandboxed tenant components are a later task. The
// C1 registry validator already gates custom definitions behind the
// "settings:manage" catalog permission.

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";

export interface CustomWidgetProps extends WidgetStateProps {
  title: string;
  icon?: LucideIcon;
  subtitle?: string;
  action?: ReactNode;
  exportSlot?: ReactNode;
  children: ReactNode;
  gridConfig?: WidgetGridConfig;
  className?: string;
}

export function CustomWidget({
  title,
  icon,
  subtitle,
  action,
  exportSlot,
  children,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: CustomWidgetProps) {
  const isEmpty = empty === true || children === undefined || children === null;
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
        <div className="min-h-0 flex-1 overflow-y-auto">{children}</div>
      )}
    </WidgetShell>
  );
}
