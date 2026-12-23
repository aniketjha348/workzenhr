"use client";

import { memo, useId, useMemo, useState, useSyncExternalStore, type ReactNode } from "react";
import { ArrowDown, ArrowUp, ArrowUpDown, ChevronLeft, ChevronRight, CircleAlert, Search, X } from "lucide-react";
import {
  getCoreRowModel,
  getFilteredRowModel,
  getPaginationRowModel,
  getSortedRowModel,
  useReactTable,
  type ColumnDef,
  type ColumnFiltersState,
  type PaginationState,
  type SortingState,
} from "@tanstack/react-table";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { EmptyState } from "./EmptyState";
import { useEmbeddedSurface } from "./card-context";
import { resolveErrorCopy } from "@/shared/utils/error-copy";
import { cn } from "@/shared/utils/cn";

// ---------- DataTable ----------

/** True at the md breakpoint and up. Server snapshot is mobile-first;
 *  this app only renders after mount (Splash gate), so there is no
 *  hydration mismatch — and only ONE DataTable branch mounts, so
 *  col.render(row) runs once per row instead of twice. */
function useIsDesktop() {
  return useSyncExternalStore(
    (cb) => {
      const mq = window.matchMedia("(min-width: 768px)");
      mq.addEventListener("change", cb);
      return () => mq.removeEventListener("change", cb);
    },
    () => window.matchMedia("(min-width: 768px)").matches,
    () => false,
  );
}

export interface Column<T> {
  key: string;
  header: ReactNode;
  render?: (row: T) => ReactNode;
  className?: string;
  /**
   * A3: makes the header a sort toggle (TanStack sorting state, driven by
   * the raw `row[key]` value) and sets `aria-sort` from that state.
   * Declaring it is the opt-in — existing callers without it are unchanged.
   */
  sortable?: boolean;
  /** A3: adds a per-column text filter input in the toolbar above the table. */
  filterable?: boolean;
  /**
   * Legacy static sort indicator for non-sortable headers. Superseded by
   * `sortable` (which owns aria-sort); kept for existing callers.
   */
  ariaSort?: "ascending" | "descending" | "none";
  /**
   * #58: mobile card presentation.
   * - `"primary"`: always part of the card's compact summary row.
   * - `"hidden"`: never rendered in the mobile card.
   * - string: shown behind the card's "Details" disclosure, using this label.
   * Omitted = listed as a Details row under the header text.
   */
  mobile?: "primary" | "hidden" | string;
}

/**
 * Opt-in row selection (#47). Controlled: the consumer owns the key set, so
 * bulk actions can clear it after partial failures. The leading checkbox
 * column renders in BOTH branches - the desktop table and the mobile card
 * list - which is why the feature stayed off until a real consumer existed.
 */
export interface DataTableSelection<T> {
  selected: ReadonlySet<string>;
  onChange: (next: Set<string>) => void;
  /** Accessible name for a row checkbox. Default: "Row N". */
  rowLabel?: (row: T, index: number) => string;
  /** Rows that cannot be selected (rendered as a disabled checkbox). */
  isRowSelectable?: (row: T) => boolean;
}

export interface DataTableProps<T> {
  columns: Column<T>[];
  rows: T[];
  loading?: boolean;
  /**
   * True when the backing query failed (shows the error state). Pass the
   * query error object instead of `true` when available so the copy can
   * distinguish connectivity failures from server errors (#34).
   */
  error?: unknown;
  onRetry?: () => void;
  errorTitle?: string;
  errorDescription?: string;
  rowKey: (row: T, index: number) => string;
  onRowClick?: (row: T) => void;
  emptyState?: ReactNode;
  emptyTitle?: string;
  emptyDescription?: string;
  /** Primary action rendered inside the default empty state (e.g. "Add employee"). */
  emptyAction?: ReactNode;
  page?: number;
  total?: number;
  pageSize?: number;
  onPageChange?: (page: number) => void;
  compact?: boolean;
  /**
   * A3: opt into client-side pagination over `rows` (TanStack pagination
   * row model, `pageSize` rows per page). Server pagination wins when
   * `total`/`onPageChange` are supplied — those callers keep their
   * controlled page chunk and footer exactly as before.
   */
  pagination?: boolean;
  /** A3: toolbar slot above the table, right-aligned (e.g. E3's export button). */
  exportSlot?: ReactNode;
  /** Opt-in row selection, rendered on desktop and mobile alike (#47). */
  selection?: DataTableSelection<T>;
}

// Memoized rows (Phase 1 Batch 0): a skipped row skips all its cells. The
// cast restores the generic signature memo() would otherwise erase.
function DesktopRowInner<T>({
  row,
  columns,
  onRowClick,
  compact,
  index,
  selectable,
  selected,
  onToggleSelected,
  selectionLabel,
}: {
  row: T;
  columns: Column<T>[];
  onRowClick?: (row: T) => void;
  compact?: boolean;
  /** Position within the rendered page (A3: asserted by sorting tests/consumers). */
  index: number;
  selectable?: boolean;
  selected?: boolean;
  onToggleSelected?: () => void;
  selectionLabel?: string;
}) {
  return (
    <TableRow
      data-row-index={index}
      data-selected={selected ? "" : undefined}
      className={cn("even:bg-muted/20", onRowClick && "cursor-pointer focus-visible:bg-muted/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring", selected && "bg-muted/30")}
      onClick={onRowClick ? () => onRowClick(row) : undefined}
      tabIndex={onRowClick ? 0 : undefined}
      onKeyDown={
        onRowClick
          ? (e) => {
              if (e.target !== e.currentTarget) return;
              if (e.key === "Enter" || e.key === " ") {
                e.preventDefault();
                onRowClick(row);
              }
            }
          : undefined
      }
    >
      {onToggleSelected && (
        <TableCell className="w-10 pr-0">
          {/* stopPropagation: ticking the box must never open the row. */}
          <span onClick={(e) => e.stopPropagation()}>
            <Checkbox
              checked={!!selected}
              disabled={!selectable}
              aria-label={selectionLabel}
              onCheckedChange={() => onToggleSelected()}
            />
          </span>
        </TableCell>
      )}
      {columns.map((col) => (
        <TableCell key={col.key} className={cn(compact ? "py-2.5" : undefined, col.className, "tabular-nums")}>
          {col.render ? col.render(row) : String((row as Record<string, unknown>)[col.key] ?? "—")}
        </TableCell>
      ))}
    </TableRow>
  );
}
const DesktopRow = memo(DesktopRowInner) as typeof DesktopRowInner;

/** Visible label for a column in the mobile card — never the raw key. */
function mobileLabelOf<T>(col: Column<T>): string {
  if (typeof col.mobile === "string" && col.mobile !== "primary" && col.mobile !== "hidden") {
    return col.mobile;
  }
  if (typeof col.header === "string") return col.header;
  // React/sortable header: prefer its text content, else a title-cased key.
  const text = headerTextOf(col.header);
  if (text) return text;
  const words = col.key.replace(/[_-]+/g, " ").trim();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** Best-effort text from a React node tree (sortable button labels etc.). */
function headerTextOf(node: ReactNode): string {
  if (typeof node === "string") return node.trim();
  if (typeof node === "number") return String(node);
  if (Array.isArray(node)) return node.map(headerTextOf).join(" ").trim();
  if (node && typeof node === "object" && "props" in node) {
    const children = (node as { props?: { children?: ReactNode } }).props?.children;
    const text = headerTextOf(children);
    if (text) return text;
  }
  return "";
}

function MobileRowInner<T>({
  row,
  infoColumns,
  primaryColumns,
  detailsColumns,
  actionColumns,
  onRowClick,
  index,
  selectable,
  selected,
  onToggleSelected,
  selectionLabel,
  idPrefix,
}: {
  row: T;
  /** All non-action, non-hidden columns (used for the accessible name). */
  infoColumns: Column<T>[];
  primaryColumns: Column<T>[];
  detailsColumns: Column<T>[];
  actionColumns: Column<T>[];
  onRowClick?: (row: T) => void;
  index: number;
  selectable?: boolean;
  selected?: boolean;
  onToggleSelected?: () => void;
  selectionLabel?: string;
  idPrefix: string;
}) {
  const cell = (col: Column<T>) =>
    col.render ? col.render(row) : String((row as Record<string, unknown>)[col.key] ?? "—");
  return (
    <li
      data-row-index={index}
      data-selected={selected ? "" : undefined}
      className={cn("p-3", onRowClick && "cursor-pointer focus-visible:bg-muted/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring", selected && "bg-muted/30")}
      onClick={onRowClick ? () => onRowClick(row) : undefined}
      tabIndex={onRowClick ? 0 : undefined}
      onKeyDown={
        onRowClick
          ? (e) => {
              if (e.target !== e.currentTarget) return;
              if (e.key === "Enter" || e.key === " ") {
                e.preventDefault();
                onRowClick(row);
              }
            }
          : undefined
      }
    >
      {onToggleSelected && (
        <div className="mb-2 flex items-center gap-2" onClick={(e) => e.stopPropagation()}>
          <Checkbox
            id={`${idPrefix}-mobile-select-${index}`}
            checked={!!selected}
            disabled={!selectable}
            onCheckedChange={() => onToggleSelected()}
          />
          <label htmlFor={`${idPrefix}-mobile-select-${index}`} className="text-xs font-medium text-muted-foreground">
            {selectionLabel}
          </label>
        </div>
      )}
      {/* #58: compact summary row — the decision-relevant fields stay visible. */}
      {primaryColumns.length > 0 && (
        <div className="space-y-1">
          {primaryColumns.map((col) => (
            <div key={col.key} className="min-w-0 text-sm">
              {/* Primary values are unlabelled visually; name them for AT. */}
              <span className="sr-only">{mobileLabelOf(col)}: </span>
              {cell(col)}
            </div>
          ))}
        </div>
      )}
      {detailsColumns.length > 0 && (
        <details className="group mt-2" onClick={(e) => e.stopPropagation()}>
          <summary className="-mx-1 inline-flex min-h-11 cursor-pointer list-none items-center gap-1 rounded-md px-1 text-xs font-medium text-muted-foreground outline-none transition-colors marker:content-none hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring/60 [&::-webkit-details-marker]:hidden">
            <ChevronRight className="h-3.5 w-3.5 transition-transform group-open:rotate-90" aria-hidden="true" />
            Details
          </summary>
          <dl className="mt-1.5 space-y-1.5">
            {detailsColumns.map((col) => (
              <div key={col.key} className="flex items-start justify-between gap-3">
                <dt className="shrink-0 text-xs font-medium text-muted-foreground">{mobileLabelOf(col)}</dt>
                <dd className="min-w-0 text-right text-sm">{cell(col)}</dd>
              </div>
            ))}
          </dl>
        </details>
      )}
      {primaryColumns.length === 0 && detailsColumns.length === 0 && (
        <div className="space-y-1.5">
          {infoColumns.map((col) => (
            <div key={col.key} className="flex items-start justify-between gap-3">
              <span className="shrink-0 text-xs font-medium text-muted-foreground">{mobileLabelOf(col)}</span>
              <span className="min-w-0 text-right text-sm">{cell(col)}</span>
            </div>
          ))}
        </div>
      )}
      {actionColumns.length > 0 && (
        <div className="space-y-1.5">
          {actionColumns.map((col) => (
            <div key={col.key} className="pt-1" onClick={(e) => e.stopPropagation()}>
              {col.render?.(row)}
            </div>
          ))}
        </div>
      )}
    </li>
  );
}
const MobileRow = memo(MobileRowInner) as typeof MobileRowInner;

function DataTableInner<T>({
  columns,
  rows,
  loading,
  error,
  onRetry,
  errorTitle,
  errorDescription,
  rowKey,
  onRowClick,
  emptyState,
  emptyTitle = "Nothing here yet",
  emptyDescription,
  emptyAction,
  page,
  total,
  pageSize = 15,
  onPageChange,
  compact,
  pagination,
  exportSlot,
  selection,
}: DataTableProps<T>) {
  const isDesktop = useIsDesktop();
  const tableId = useId();
  const errorCopy = error
    ? resolveErrorCopy({
        error: typeof error === "boolean" ? undefined : error,
        defaultTitle: errorTitle ?? "Couldn't load this list",
        defaultDescription:
          errorDescription ?? "Something went wrong while fetching data. Check your connection and try again.",
        titleOverride: errorTitle,
        descriptionOverride: errorDescription,
      })
    : null;
  const resolvedErrorTitle = errorCopy?.title ?? errorTitle ?? "Couldn't load this list";
  const resolvedErrorDescription =
    errorCopy?.description ??
    errorDescription ??
    "Something went wrong while fetching data. Check your connection and try again.";

  // ----- A3: headless state via @tanstack/react-table (inside DataTable) --
  // Features are opt-in per column/flag, so existing callers (server-paginated,
  // unsorted/unfiltered) keep byte-identical behaviour: no sparse row models
  // are registered for them and the core row model returns `rows` untouched.
  // Sorting/filtering use the raw `row[key]` value; `render` stays purely
  // presentational (as it was before A3). Row selection (#47) is opt-in via
  // the `selection` prop and renders on BOTH branches; virtualization is
  // still a deliberate follow-up.
  const sortingEnabled = columns.some((c) => c.sortable);
  const filteringEnabled = columns.some((c) => c.filterable);
  const serverPaginated = total !== undefined || onPageChange !== undefined;
  const clientPaginated = pagination === true && !serverPaginated;

  const [sorting, setSorting] = useState<SortingState>([]);
  const [columnFilters, setColumnFilters] = useState<ColumnFiltersState>([]);
  const [paginationState, setPaginationState] = useState<PaginationState>({ pageIndex: 0, pageSize });

  const columnDefs = useMemo<ColumnDef<T>[]>(
    () =>
      columns.map((col) => ({
        id: col.key,
        accessorFn: (row: T) => (row as Record<string, unknown>)[col.key],
        enableSorting: !!col.sortable,
        // Always ascend first (TanStack otherwise descends first for
        // numeric columns, which surprises header-click users).
        sortDescFirst: false,
        // Type-aware compare: the default alphanumeric fn orders numbers
        // lexically (10 < 100 < 9). Numbers sort numerically; strings use
        // numeric collation so "User 2" precedes "User 10".
        sortingFn: (rowA, rowB, columnId) => {
          const a = rowA.getValue(columnId);
          const b = rowB.getValue(columnId);
          if (typeof a === "number" && typeof b === "number") return a - b;
          return String(a ?? "").localeCompare(String(b ?? ""), undefined, {
            numeric: true,
            sensitivity: "base",
          });
        },
        enableColumnFilter: !!col.filterable,
        filterFn: (row, columnId, filterValue) =>
          String(row.getValue(columnId) ?? "")
            .toLowerCase()
            .includes(String(filterValue).toLowerCase()),
      })),
    [columns],
  );

  // eslint-disable-next-line react-hooks/incompatible-library -- TanStack table instances cannot be compiler-memoized; processedRows is recomputed from table state every render, so skipping is safe.
  const table = useReactTable<T>({
    data: rows,
    columns: columnDefs,
    state: { sorting, columnFilters, pagination: paginationState },
    onSortingChange: setSorting,
    onColumnFiltersChange: setColumnFilters,
    onPaginationChange: setPaginationState,
    autoResetPageIndex: clientPaginated,
    getCoreRowModel: getCoreRowModel(),
    ...(sortingEnabled ? { getSortedRowModel: getSortedRowModel() } : {}),
    ...(filteringEnabled ? { getFilteredRowModel: getFilteredRowModel() } : {}),
    ...(clientPaginated ? { getPaginationRowModel: getPaginationRowModel() } : {}),
  });

  const processedRows = table.getRowModel().rows.map((r) => r.original);
  const filteredCount = filteringEnabled ? table.getFilteredRowModel().rows.length : rows.length;
  const hasActiveFilter = filteringEnabled && columnFilters.some((f) => f.value !== "" && f.value != null);

  // ----- #47: opt-in selection on the current page -----------------------
  // Select-all is page-scoped (the header box never reaches rows the user
  // cannot see), and the consumer owns the set so a bulk action can clear it.
  const selectableOnPage = selection
    ? processedRows
        .map((row, index) => ({ key: rowKey(row, index), row }))
        .filter(({ row }) => !selection.isRowSelectable || selection.isRowSelectable(row))
        .map(({ key }) => key)
    : [];
  const allPageSelected =
    selectableOnPage.length > 0 && selectableOnPage.every((key) => selection!.selected.has(key));
  const somePageSelected =
    !allPageSelected && selectableOnPage.some((key) => selection!.selected.has(key));
  const togglePageSelection = () => {
    if (!selection) return;
    const next = new Set(selection.selected);
    if (allPageSelected) selectableOnPage.forEach((key) => next.delete(key));
    else selectableOnPage.forEach((key) => next.add(key));
    selection.onChange(next);
  };
  const toggleRowSelection = (key: string) => {
    if (!selection) return;
    const next = new Set(selection.selected);
    if (next.has(key)) next.delete(key);
    else next.add(key);
    selection.onChange(next);
  };

  const effectiveEmptyTitle = hasActiveFilter ? "No results match your filters" : emptyTitle;
  const resolvedEmptyAction =
    emptyAction ??
    (hasActiveFilter ? (
      <Button type="button" variant="outline" size="sm" onClick={() => setColumnFilters([])}>
        Clear filters
      </Button>
    ) : undefined);

  const effectiveTotal = clientPaginated ? filteredCount : total;
  const totalPages =
    effectiveTotal !== undefined ? Math.max(1, Math.ceil(effectiveTotal / pageSize)) : undefined;
  const currentPage = clientPaginated ? paginationState.pageIndex + 1 : (page ?? 1);
  const handlePageChange = (next: number) => {
    if (clientPaginated) {
      setPaginationState((s) => ({ ...s, pageIndex: next - 1 }));
    } else {
      onPageChange?.(next);
    }
  };
  const headerText = (col: Column<T>) => (typeof col.header === "string" ? col.header : col.key);
  const filterValueFor = (id: string) => {
    const f = columnFilters.find((cf) => cf.id === id);
    return typeof f?.value === "string" ? f.value : "";
  };
  // Hoisted out of the per-row map (was filter() per row per render).
  const isEmbedded = useEmbeddedSurface();
  const mobileInfoColumns = useMemo(
    () => columns.filter((c) => c.key !== "actions" && c.mobile !== "hidden"),
    [columns],
  );
  // #58: explicit "primary" columns form the compact summary; everything else
  // that is not hidden lives behind the card's Details disclosure.
  const mobilePrimaryColumns = useMemo(
    () => mobileInfoColumns.filter((c) => c.mobile === "primary"),
    [mobileInfoColumns],
  );
  const mobileDetailColumns = useMemo(
    () => (mobilePrimaryColumns.length > 0 ? mobileInfoColumns.filter((c) => c.mobile !== "primary") : []),
    [mobileInfoColumns, mobilePrimaryColumns],
  );
  const mobileActionColumns = useMemo(() => columns.filter((c) => c.key === "actions"), [columns]);
  return (
    <div className="space-y-3" aria-busy={loading || undefined}>
      {loading && (
        <span role="status" className="sr-only">
          Loading…
        </span>
      )}
      {(filteringEnabled || exportSlot) && (
        <div className="flex flex-wrap items-center gap-3 rounded-lg border border-border bg-card p-3 shadow-xs">
          {filteringEnabled && (
            <>
              {columns
                .filter((c) => c.filterable)
                .map((col) => (
                  <div key={col.key} className="relative min-w-48 flex-1 sm:max-w-xs">
                    <Search
                      className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground"
                      aria-hidden="true"
                    />
                    <Input
                      placeholder={`Filter ${headerText(col)}…`}
                      aria-label={`Filter by ${headerText(col)}`}
                      value={filterValueFor(col.key)}
                      onChange={(e) => table.getColumn(col.key)?.setFilterValue(e.target.value)}
                      className="h-10 w-full bg-muted/40 pl-9"
                    />
                  </div>
                ))}
              {hasActiveFilter && (
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  onClick={() => setColumnFilters([])}
                  className="h-10 px-3 text-muted-foreground hover:text-foreground"
                >
                  <X className="h-3.5 w-3.5" aria-hidden="true" />
                  Clear all filters
                </Button>
              )}
            </>
          )}
          {exportSlot && <div className="ml-auto flex items-center gap-2">{exportSlot}</div>}
        </div>
      )}
      <div className={cn("overflow-hidden rounded-lg border bg-card shadow-card", isEmbedded && "border-0 bg-transparent shadow-none")}>
        {/* Only one branch mounts (useIsDesktop) so col.render runs once per row. */}
        {isDesktop ? (
        <div className="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow className="bg-muted/50 hover:bg-muted/50">
                {selection && (
                  <TableHead className="w-10 pr-0">
                    <span className="sr-only">Select</span>
                    <Checkbox
                      checked={allPageSelected}
                      indeterminate={somePageSelected}
                      disabled={selectableOnPage.length === 0}
                      aria-label="Select all rows on this page"
                      onCheckedChange={togglePageSelection}
                    />
                  </TableHead>
                )}
                {columns.map((col) => {
                  const tanstackCol = col.sortable ? table.getColumn(col.key) : undefined;
                  const direction = tanstackCol?.getIsSorted();
                  const ariaSort = col.sortable
                    ? direction === "asc"
                      ? "ascending"
                      : direction === "desc"
                        ? "descending"
                        : "none"
                    : col.ariaSort;
                  const hasHeader = col.header !== "" && col.header !== null && col.header !== undefined;
                  return (
                    <TableHead key={col.key} className={cn(col.className, "whitespace-nowrap text-xs font-semibold uppercase tracking-wide text-muted-foreground")} aria-sort={ariaSort}>
                      {col.sortable ? (
                        <button
                          type="button"
                          onClick={tanstackCol?.getToggleSortingHandler()}
                          className="inline-flex items-center gap-1 rounded-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                        >
                          {col.header}
                          {direction === "asc" ? (
                            <ArrowUp className="h-3.5 w-3.5" aria-hidden="true" />
                          ) : direction === "desc" ? (
                            <ArrowDown className="h-3.5 w-3.5" aria-hidden="true" />
                          ) : (
                            <ArrowUpDown className="h-3.5 w-3.5 opacity-50" aria-hidden="true" />
                          )}
                        </button>
                      ) : hasHeader ? (
                        col.header
                      ) : (
                        <span className="sr-only">{col.key === "actions" ? "Actions" : col.key.replace(/[-_]/g, " ")}</span>
                      )}
                    </TableHead>
                  );
                })}
              </TableRow>
            </TableHeader>
            <TableBody>
              {loading ? (
                Array.from({ length: 6 }).map((_, i) => (
                  <TableRow key={i}>
                    {selection && (
                      <TableCell>
                        <Skeleton className="h-4 w-4" />
                      </TableCell>
                    )}
                    {columns.map((col, j) => (
                      <TableCell key={col.key}>
                        <Skeleton
                          className="h-4 w-full"
                          style={{
                            maxWidth: `${64 + ((i * 17 + j * 23) % 48)}px`,
                            opacity: Math.max(0.45, 1 - i * 0.08),
                          }}
                        />
                      </TableCell>
                    ))}
                  </TableRow>
                ))
              ) : error ? (
                <TableRow>
                  <TableCell colSpan={columns.length + (selection ? 1 : 0)} className="p-0">
                    <div role="alert" className="flex flex-col items-center gap-3 px-6 py-12 text-center">
                      <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-danger-subtle">
                        <CircleAlert className="h-5 w-5 text-danger" aria-hidden="true" />
                      </span>
                      <div>
                        <p className="text-sm font-medium">{resolvedErrorTitle}</p>
                        <p className="mx-auto mt-1 max-w-sm text-sm text-muted-foreground">{resolvedErrorDescription}</p>
                      </div>
                      {onRetry && (
                        <Button type="button" variant="outline" size="sm" onClick={onRetry}>
                          Try again
                        </Button>
                      )}
                    </div>
                  </TableCell>
                </TableRow>
              ) : processedRows.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={columns.length + (selection ? 1 : 0)} className="p-0">
                    {emptyState ?? <EmptyState headingLevel={2} title={effectiveEmptyTitle} description={emptyDescription} action={resolvedEmptyAction} className="border-0 bg-transparent" />}
                  </TableCell>
                </TableRow>
              ) : (
                processedRows.map((row, i) => {
                  const key = rowKey(row, i);
                  return (
                    <DesktopRow
                      key={key}
                      row={row}
                      columns={columns}
                      onRowClick={onRowClick}
                      compact={compact}
                      index={i}
                      selectable={!selection?.isRowSelectable || selection.isRowSelectable(row)}
                      selected={selection?.selected.has(key)}
                      onToggleSelected={selection ? () => toggleRowSelection(key) : undefined}
                      selectionLabel={selection?.rowLabel ? selection.rowLabel(row, i) : `Row ${i + 1}`}
                    />
                  );
                })
              )}
            </TableBody>
          </Table>
        </div>
        ) : (
        <div>
          {loading ? (
            <div className="space-y-3 p-4">
              {Array.from({ length: 3 }).map((_, i) => (
                <Skeleton key={i} className="h-16 w-full" />
              ))}
            </div>
          ) : error ? (
            <div role="alert" className="flex flex-col items-center gap-3 px-6 py-10 text-center">
              <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-danger-subtle">
                <CircleAlert className="h-5 w-5 text-danger" aria-hidden="true" />
              </span>
              <div>
                <p className="text-sm font-medium">{resolvedErrorTitle}</p>
                <p className="mt-1 text-sm text-muted-foreground">{resolvedErrorDescription}</p>
              </div>
              {onRetry && (
                <Button type="button" variant="outline" size="sm" onClick={onRetry}>
                  Try again
                </Button>
              )}
            </div>
          ) : processedRows.length === 0 ? (
            <div className="p-2">
              {emptyState ?? <EmptyState headingLevel={2} title={effectiveEmptyTitle} description={emptyDescription} action={resolvedEmptyAction} className="border-0 bg-transparent" />}
            </div>
          ) : (
            <ul className="divide-y">
              {processedRows.map((row, i) => {
                const key = rowKey(row, i);
                return (
                  <MobileRow
                    key={key}
                    row={row}
                    infoColumns={mobileInfoColumns}
                    primaryColumns={mobilePrimaryColumns}
                    detailsColumns={mobileDetailColumns}
                    actionColumns={mobileActionColumns}
                    onRowClick={onRowClick}
                    index={i}
                    selectable={!selection?.isRowSelectable || selection.isRowSelectable(row)}
                    selected={selection?.selected.has(key)}
                    onToggleSelected={selection ? () => toggleRowSelection(key) : undefined}
                    selectionLabel={selection?.rowLabel ? selection.rowLabel(row, i) : `Row ${i + 1}`}
                    idPrefix={tableId}
                  />
                );
              })}
            </ul>
          )}
        </div>
        )}
      </div>
      {/* The count summary always renders when a total is known — a one-page
          list should still tell you how many rows there are. Page controls
          appear only when there is more than one page. */}
      {totalPages !== undefined && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-border bg-card px-4 py-3 text-xs text-muted-foreground shadow-xs">
          <span className="tabular-nums">
            Showing{" "}
            <span className="font-semibold text-foreground">
              {effectiveTotal === 0 ? 0 : (currentPage - 1) * pageSize + 1}–{Math.min(currentPage * pageSize, effectiveTotal ?? 0)}
            </span>{" "}
            of <span className="font-semibold text-foreground">{effectiveTotal}</span>
          </span>
          {totalPages > 1 && (
            <div className="flex items-center gap-2">
              <Button type="button" variant="outline" size="icon" className="h-8 w-8 rounded-lg" aria-label="Previous page" disabled={currentPage <= 1} onClick={() => handlePageChange(currentPage - 1)}>
                <ChevronLeft className="h-4 w-4" aria-hidden="true" />
              </Button>
              <span className="inline-flex h-8 min-w-24 items-center justify-center rounded-lg bg-muted/60 px-3 text-center font-medium text-foreground tabular-nums" aria-live="polite">
                Page {currentPage} of {totalPages}
              </span>
              <Button type="button" variant="outline" size="icon" className="h-8 w-8 rounded-lg" aria-label="Next page" disabled={currentPage >= totalPages} onClick={() => handlePageChange(currentPage + 1)}>
                <ChevronRight className="h-4 w-4" aria-hidden="true" />
              </Button>
            </div>
          )}
        </div>
      )}
    </div>
  );
}

/**
 * Public DataTable: memoized wrapper. Benefit requires the stable-props
 * contract at callsites (stable columns/rows/rowKey/handlers — Batch 1+);
 * until then row-level memo still helps when RQ structural sharing keeps
 * row identities stable across refetches.
 */
export const DataTable = memo(DataTableInner) as typeof DataTableInner;

/**
 * Plan-name alias (A3): the plan's "DataGrid" is this enhanced DataTable —
 * built on the ui/table.tsx primitives with TanStack headless state inside,
 * never a parallel table renderer (ledger P7).
 */
export const DataGrid = DataTable;
