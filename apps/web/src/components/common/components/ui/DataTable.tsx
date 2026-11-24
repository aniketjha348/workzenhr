"use client";

import React, { useMemo, useState } from "react";
import { ChevronLeft, ChevronRight, Search } from "lucide-react";
import { cn } from "../../utils/cn";
import { Button } from "./Button";
import { Input } from "./Input";
import { Table, type Column } from "./Table";
import { EmptyState, LoadingRows, ErrorState } from "./states";

export interface DataTableProps<T> {
  columns: Column<T>[];
  rows: T[];
  loading?: boolean;
  error?: string | null;
  onRetry?: () => void;
  searchKeys?: (row: T) => string;
  pageSize?: number;
  toolbar?: React.ReactNode;
  emptyTitle?: string;
  emptyDescription?: string;
}

export function DataTable<T extends { id?: string }>({
  columns,
  rows,
  loading,
  error,
  onRetry,
  searchKeys,
  pageSize = 10,
  toolbar,
  emptyTitle = "Nothing here yet",
  emptyDescription,
}: DataTableProps<T>) {
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(1);

  const filtered = useMemo(() => {
    if (!search || !searchKeys) return rows;
    const q = search.toLowerCase();
    return rows.filter((r) => searchKeys(r).toLowerCase().includes(q));
  }, [rows, search, searchKeys]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const safePage = Math.min(page, totalPages);
  const pageRows = filtered.slice((safePage - 1) * pageSize, safePage * pageSize);

  if (error) return <ErrorState message={error} onRetry={onRetry} />;

  return (
    <div className="space-y-3">
      {(searchKeys || toolbar) && (
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
          <div className="relative w-full max-w-xs">
            <Search className="absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" aria-hidden />
            <Input value={search} onChange={(e) => { setSearch(e.target.value); setPage(1); }} placeholder="Search..." aria-label="Search table" className="pl-8" />
          </div>
          {toolbar}
        </div>
      )}

      {loading ? (
        <div className="rounded-lg border border-stone-200 bg-white p-4"><LoadingRows rows={6} /></div>
      ) : pageRows.length === 0 ? (
        <EmptyState title={emptyTitle} description={emptyDescription} />
      ) : (
        <Table columns={columns} rows={pageRows} />
      )}

      {filtered.length > pageSize && (
        <div className="flex items-center justify-between text-sm text-stone-500">
          <span className="tabular-nums">Showing {(safePage - 1) * pageSize + 1}–{Math.min(safePage * pageSize, filtered.length)} of {filtered.length}</span>
          <div className="flex items-center gap-1">
            <Button variant="outline" size="icon" aria-label="Previous page" disabled={safePage <= 1} onClick={() => setPage((p) => p - 1)}>
              <ChevronLeft className="h-4 w-4" aria-hidden />
            </Button>
            <span className={cn("px-2 tabular-nums")}>{safePage} / {totalPages}</span>
            <Button variant="outline" size="icon" aria-label="Next page" disabled={safePage >= totalPages} onClick={() => setPage((p) => p + 1)}>
              <ChevronRight className="h-4 w-4" aria-hidden />
            </Button>
          </div>
        </div>
      )}
    </div>
  );
}
