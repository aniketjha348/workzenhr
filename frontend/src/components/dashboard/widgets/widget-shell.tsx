"use client";

// WidgetShell + shared widget states (Task C3).
//
// One consistent frame for every built-in widget: card tokens
// (border / bg-card / shadow-card / rounded-lg), p-4 padding, a header
// (icon + title + subtitle, actions/export slot on the right) and a
// flex-1 body. KPIWidget and ChartWidget delegate the shell to their
// A3 cards (KPICard/StatCard and ChartCard own equivalent chrome) and
// use WidgetShell only for their loading/error/empty states; every
// other widget renders inside WidgetShell for all states. When C3
// widgets mount inside C2's WidgetPlacement (which also draws a
// border), the nested card is intentional padding insulation — the
// placement stays a neutral position/size frame.
//
// Min heights derive from the C1 gridConfig default row size (C2 rows
// are 80px): `minH` rows * 80px, falling back per widget type. Inside
// the grid the placement row span already guarantees this height; the
// min-height matters for standalone use and smaller placements.
//
// State contract (every widget): `error` (message string) ->
// InlineErrorMessage, `loading` -> labelled skeleton, `empty` ->
// EmptyState. Precedence: error > loading > empty. All props only —
// widgets never fetch (C4's page owns TanStack queries and passes data).

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import { Skeleton } from "@/components/ui/skeleton";
import { useEmbeddedSurface } from "@/components/shared/card-context";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { cn } from "@/shared/utils/cn";
import type { WidgetGridConfig } from "@/lib/widgets/types";

/** C2 dashboard grid row height in px (auto-rows-[5rem]). */
export const WIDGET_GRID_ROW_PX = 80;

/** Standalone min-height for a widget from its C1 grid config. */
export function widgetMinHeight(
  gridConfig: WidgetGridConfig | undefined,
  fallbackMinRows: number,
): number {
  const rows = gridConfig?.minH ?? fallbackMinRows;
  return Math.max(1, rows) * WIDGET_GRID_ROW_PX;
}

/** Props every widget exposes for the shared loading/empty/error states. */
export interface WidgetStateProps {
  loading?: boolean;
  /** Force the empty state (widgets also derive emptiness from data). */
  empty?: boolean;
  /** Error message; non-empty renders InlineErrorMessage. */
  error?: string | null;
  onRetry?: () => void;
  emptyTitle?: string;
  emptyDescription?: string;
}

/** Labelled skeleton block for a widget loading state. */
export function WidgetSkeleton({ title, lines = 3 }: { title: string; lines?: number }) {
  return (
    <div
      role="status"
      aria-busy="true"
      aria-label={`Loading ${title}`}
      className="flex flex-1 flex-col gap-2"
    >
      {Array.from({ length: lines }).map((_, i) => (
        <Skeleton key={i} className="h-4 w-full" />
      ))}
      <span className="sr-only">Loading {title}…</span>
    </div>
  );
}

/**
 * The shared state view: error -> InlineErrorMessage, else loading ->
 * WidgetSkeleton, else empty -> EmptyState, else null. Widgets compute
 * their derived emptiness and pass it as `empty`, then branch on
 * `hasWidgetState` (or render this inside their shell when they know a
 * state applies) so the happy path never mounts alert/status live
 * regions with nothing to say.
 */
export function WidgetStateView({
  title,
  loading,
  error,
  onRetry,
  empty,
  emptyTitle,
  emptyDescription,
  skeletonLines,
}: WidgetStateProps & { title: string; skeletonLines?: number }): ReactNode {
  if (typeof error === "string" && error.trim() !== "") {
    return <InlineErrorMessage message={error} onRetry={onRetry} />;
  }
  if (loading) return <WidgetSkeleton title={title} lines={skeletonLines} />;
  if (empty) {
    return (
      <EmptyState
        title={emptyTitle ?? "No data yet"}
        description={emptyDescription}
        className="flex-1 py-8"
      />
    );
  }
  return null;
}

/** True when any of the shared states should replace widget content. */
export function hasWidgetState({
  loading,
  error,
  empty,
}: Pick<WidgetStateProps, "loading" | "error" | "empty">): boolean {
  return Boolean(loading || empty || (typeof error === "string" && error.trim() !== ""));
}

export interface WidgetShellProps {
  title: string;
  icon?: LucideIcon;
  subtitle?: string;
  /** Header actions rendered before `exportSlot` (right-aligned). */
  action?: ReactNode;
  /** E12 ExportButton (or any export affordance) in the header. */
  exportSlot?: ReactNode;
  children: ReactNode;
  className?: string;
  /** Explicit min-height (px); wins over gridConfig-derived height. */
  minHeight?: number;
  gridConfig?: WidgetGridConfig;
  /** Fallback min rows when no gridConfig is supplied (C1 defaults: 3). */
  fallbackMinRows?: number;
  /** Suppresses outer border/shadow when inside WidgetPlacement. */
  embedded?: boolean;
}

/** The consistent widget frame: header + body on card tokens. */
export function WidgetShell({
  title,
  icon: Icon,
  subtitle,
  action,
  exportSlot,
  children,
  className,
  minHeight,
  gridConfig,
  fallbackMinRows = 3,
  embedded,
}: WidgetShellProps) {
  const inPlacement = useEmbeddedSurface();
  const isEmbedded = embedded ?? inPlacement;
  const resolvedMinHeight = isEmbedded ? undefined : (minHeight ?? widgetMinHeight(gridConfig, fallbackMinRows));
  const ShellTag = isEmbedded ? "div" : "section";
  return (
    <ShellTag
      data-slot="widget-shell"
      aria-label={isEmbedded ? undefined : title}
      style={resolvedMinHeight !== undefined ? { minHeight: resolvedMinHeight } : undefined}
      className={cn(
        "flex h-full min-h-0 flex-col gap-3 p-4 text-card-foreground",
        !isEmbedded && "rounded-lg border bg-card shadow-card",
        className,
      )}
    >
      {/* erp-ui-kit pattern: the shell's leading icon sits in a tinted chip
          (brand-primary on card), matching PageHeader/StatCard so every framed
          surface opens with the same icon language. */}
      <div className="flex items-start justify-between gap-2">
        <div className="flex min-w-0 items-start gap-2.5">
          {Icon ? (
            <span
              aria-hidden="true"
              className="mt-0.5 flex size-7 shrink-0 items-center justify-center rounded-md bg-primary/10 text-primary-strong ring-1 ring-inset ring-black/[0.04] dark:ring-white/[0.06]"
            >
              <Icon className="size-4" />
            </span>
          ) : null}
          <div className="min-w-0">
            <h3 className="truncate text-sm font-semibold">{title}</h3>
            {subtitle ? (
              <p className="text-muted-foreground truncate text-xs">{subtitle}</p>
            ) : null}
          </div>
        </div>
        {(action || exportSlot) && (
          <div className="flex shrink-0 items-center gap-2">
            {action}
            {exportSlot}
          </div>
        )}
      </div>
      {children}
    </ShellTag>
  );
}
