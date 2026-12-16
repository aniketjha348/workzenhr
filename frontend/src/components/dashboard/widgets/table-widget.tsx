"use client";

// TableWidget (Task C3): shared/DataTable inside the widget shell.
//
// A3-M2 RULE (the server-pagination trap): DataTable's client
// sort/filter/pagination row models operate ONLY over the rows in
// hand — the `rows` array it is given. This widget therefore REQUIRES
// an explicit `paginationMode` (mirroring C1 TableWidgetDataSource):
//
// - `"client"`: `rows` is the COMPLETE (filtered) result set, so
//   client sort/filter/pagination correctly span the whole set.
//   `clientSortable`/`clientFilterable` enable DataTable's per-column
//   client sorting/filtering over the rows in hand.
// - `"server"`: `rows` is ONE page chunk plus `total`. Client
//   sorting/filtering is FORCIBLY DISABLED here (even if a column or
//   `clientSortable` asks for it) with a visible note saying so:
//   enabling it would silently sort/filter only the current page
//   (the sort-on-page trap). Page changes go to `onPageChange` for
//   server refetch; sort/filter must be sent as server query params
//   by the caller. The C1 validator likewise rejects definitions
//   pairing server pagination with clientSortable/clientFilterable.
//
// Export (E12/P13 complete-rows contract): built-in ExportButton is
// wired ONLY over a complete dataset — in client mode that is `rows`
// itself; in server mode the caller must supply `exportRows` (the
// full filtered set fetched separately) or export is omitted cleanly.
// A page slice is never exported. `expectedTotal` is forwarded so the
// dev-mode partial-dataset warning can fire on mismatch.

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import { DataTable, type Column } from "@/components/shared/DataTable";
import { ExportButton } from "@/components/export/export-button";
import type { ExportColumn, ExportFormat } from "@/lib/export/export-service";
import type { TablePaginationMode, WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";

export interface TableWidgetProps<T> extends WidgetStateProps {
  title: string;
  icon?: LucideIcon;
  subtitle?: string;
  action?: ReactNode;
  /** Caller-owned export affordance (complete-rows contract applies). */
  exportSlot?: ReactNode;
  columns: readonly Column<T>[];
  /** Client mode: complete set. Server mode: one page chunk. */
  rows: readonly T[];
  /** REQUIRED M2 mode — see module header. No safe default exists. */
  paginationMode: TablePaginationMode;
  /** Client mode only: enable DataTable sorting over the rows in hand. */
  clientSortable?: boolean;
  /** Client mode only: enable DataTable filtering over the rows in hand. */
  clientFilterable?: boolean;
  pageSize?: number;
  /** Server mode: total rows across all pages. */
  total?: number;
  /** Server mode: current 1-based page. */
  page?: number;
  /** Server mode: refetch trigger for the next page chunk. */
  onPageChange?: (page: number) => void;
  rowKey?: (row: T, index: number) => string;
  onRowClick?: (row: T) => void;
  /** Wire built-in E12 ExportButton (complete rows only — see header). */
  exportable?: boolean;
  /** Server mode: the COMPLETE filtered dataset for export, if any. */
  exportRows?: readonly T[];
  exportFilename?: string;
  exportFormats?: readonly ExportFormat[];
  /** Complete-row guard forwarded to ExportButton (dev warn). */
  expectedTotal?: number;
  gridConfig?: WidgetGridConfig;
  className?: string;
}

function defaultRowKey<T>(row: T, index: number): string {
  const record = row as Record<string, unknown> | null;
  const id = record?.id;
  return id !== undefined && id !== null ? String(id) : String(index);
}

export function TableWidget<T>({
  title,
  icon,
  subtitle,
  action,
  exportSlot,
  columns,
  rows,
  paginationMode,
  clientSortable,
  clientFilterable,
  pageSize,
  total,
  page,
  onPageChange,
  rowKey,
  onRowClick,
  exportable,
  exportRows,
  exportFilename,
  exportFormats,
  expectedTotal,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: TableWidgetProps<T>) {
  const isClient = paginationMode === "client";
  const derivedEmpty =
    rows.length === 0 && (isClient || total === undefined || total === 0);
  const isEmpty = empty === true || derivedEmpty;
  const showState = hasWidgetState({ loading, error, empty: isEmpty });

  if (showState) {
    return (
      <WidgetShell
        title={title}
        icon={icon}
        subtitle={subtitle}
        action={action}
        gridConfig={gridConfig}
        fallbackMinRows={3}
        className={className}
      >
        <WidgetStateView
          title={title}
          loading={loading}
          error={error}
          onRetry={onRetry}
          empty={isEmpty}
          emptyTitle={emptyTitle}
          emptyDescription={emptyDescription}
        />
      </WidgetShell>
    );
  }

  // M2 enforcement at the component boundary: server mode strips every
  // client sort/filter affordance regardless of column/caller flags.
  const effectiveColumns: Column<T>[] = columns.map((col) => ({
    ...col,
    sortable: isClient ? (clientSortable ?? col.sortable ?? false) : false,
    filterable: isClient ? (clientFilterable ?? col.filterable ?? false) : false,
  }));

  // E12 complete-rows: built-in export only ever receives a complete
  // set — client rows in hand, or caller-supplied server `exportRows`.
  const completeExportRows = isClient ? rows : exportRows;
  const exportColumns: ExportColumn<T>[] = columns.map((col) => ({
    key: col.key as unknown as Extract<keyof T, string>,
    label: typeof col.header === "string" ? col.header : col.key,
  }));
  const resolvedExportSlot =
    exportSlot || (exportable && completeExportRows !== undefined) ? (
      <>
        {exportable && completeExportRows !== undefined && (
          <ExportButton<T>
            rows={completeExportRows}
            columns={exportColumns}
            filename={exportFilename ?? title}
            formats={exportFormats}
            expectedTotal={expectedTotal ?? completeExportRows.length}
            label="Export"
          />
        )}
        {exportSlot}
      </>
    ) : undefined;

  return (
    <WidgetShell
      title={title}
      icon={icon}
      subtitle={subtitle}
      action={action}
      gridConfig={gridConfig}
      fallbackMinRows={3}
      className={className}
    >
      {!isClient && (
        <p data-widget-server-note className="text-muted-foreground text-xs">
          Sorting and filtering are handled by the server for this paginated
          table — client sorting would only apply to the rows in hand.
        </p>
      )}
      <DataTable<T>
        columns={effectiveColumns}
        rows={[...rows]}
        rowKey={rowKey ?? defaultRowKey}
        onRowClick={onRowClick}
        pageSize={pageSize}
        pagination={isClient || undefined}
        page={isClient ? undefined : page}
        total={isClient ? undefined : total}
        onPageChange={isClient ? undefined : onPageChange}
        exportSlot={resolvedExportSlot}
      />
    </WidgetShell>
  );
}
