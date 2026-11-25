"use client"
// Data table (client-side search / filter / sort / pagination) — moved from primitives.tsx.
import { useMemo, useState, type ReactNode } from "react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { ChevronLeft, ChevronRight, Search } from "lucide-react"
import { cn } from "@/lib/utils"
import { ErrorState } from "./states"
import { LoadingRows } from "./states"
import { EmptyState } from "./states"

export interface Column<T> {
  key: string
  header: string
  render: (row: T) => ReactNode
  sortValue?: (row: T) => string | number
  className?: string
  hideOnMobile?: boolean
}

export interface TableFilter<T = unknown> {
  key: string
  label: string
  options: { value: string; label: string }[]
  /** Extract the comparable value when the field is not a primitive (e.g. department.name). */
  filterValue?: (row: T) => string
}

export function DataTable<T extends { id?: string }>({ columns, rows, loading, error, onRetry, searchKeys, filters, pageSize = 10, toolbar, onRowClick, emptyTitle = "Nothing here yet", emptyDescription, emptyAction }: {
  columns: Column<T>[]
  rows: T[]
  loading?: boolean
  error?: string | null
  onRetry?: () => void
  searchKeys?: (row: T) => string
  filters?: TableFilter<T>[]
  pageSize?: number
  toolbar?: ReactNode
  onRowClick?: (row: T) => void
  emptyTitle?: string
  emptyDescription?: string
  emptyAction?: ReactNode
}) {
  const [search, setSearch] = useState("")
  const [filterVals, setFilterVals] = useState<Record<string, string>>({})
  const [sortKey, setSortKey] = useState<string | null>(null)
  const [sortDir, setSortDir] = useState<"asc" | "desc">("asc")
  const [page, setPage] = useState(1)
  const doSearch = (v: string) => { setSearch(v); setPage(1) }
  const doFilter = (key: string, v: string) => { setFilterVals((prev) => ({ ...prev, [key]: v })); setPage(1) }

  const filtered = useMemo(() => {
    let out = rows
    if (search && searchKeys) {
      const s = search.toLowerCase()
      out = out.filter((r) => searchKeys(r).toLowerCase().includes(s))
    }
    for (const [k, v] of Object.entries(filterVals)) {
      if (v && v !== "ALL") {
        const filter = filters?.find((f) => f.key === k)
        out = out.filter((r) => (filter?.filterValue ? filter.filterValue(r) : String((r as Record<string, unknown>)[k] ?? "")) === v)
      }
    }
    if (sortKey) {
      const col = columns.find((c) => c.key === sortKey)
      if (col?.sortValue) {
        out = [...out].sort((a, b) => {
          const av = col.sortValue!(a), bv = col.sortValue!(b)
          const cmp = typeof av === "number" && typeof bv === "number" ? av - bv : String(av).localeCompare(String(bv))
          return sortDir === "asc" ? cmp : -cmp
        })
      }
    }
    return out
  }, [rows, search, filterVals, sortKey, sortDir, columns, searchKeys, filters])

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize))
  const safePage = Math.min(page, totalPages)
  const pageRows = filtered.slice((safePage - 1) * pageSize, safePage * pageSize)

  if (error) return <ErrorState message={error} onRetry={onRetry} />

  return (
    <div className="space-y-3">
      {(searchKeys || filters || toolbar) && (
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex flex-1 flex-wrap items-center gap-2">
            {searchKeys && (
              <div className="relative w-full max-w-xs">
                <Search className="absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input value={search} onChange={(e) => doSearch(e.target.value)} placeholder="Search…" className="h-9 border-stone-200 pl-8" aria-label="Search table" />
              </div>
            )}
            {filters?.map((f) => (
              <Select key={f.key} value={filterVals[f.key] || "ALL"} onValueChange={(v) => doFilter(f.key, v)}>
                <SelectTrigger className="h-9 w-auto min-w-[130px] border-stone-200" aria-label={f.label}>
                  <SelectValue placeholder={f.label} />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="ALL">All {f.label.toLowerCase()}</SelectItem>
                  {f.options.map((o) => <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>)}
                </SelectContent>
              </Select>
            ))}
          </div>
          {toolbar && <div className="flex items-center gap-2">{toolbar}</div>}
        </div>
      )}

      <div className="overflow-hidden rounded-lg border border-stone-200 bg-white">
        {loading ? (
          <div className="p-4"><LoadingRows rows={6} /></div>
        ) : pageRows.length === 0 ? (
          <div className="p-2"><EmptyState title={emptyTitle} description={emptyDescription} action={emptyAction} /></div>
        ) : (
          <div className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow className="border-stone-200 bg-stone-50/80 hover:bg-stone-50/80">
                  {columns.map((c) => (
                    <TableHead
                      key={c.key}
                      aria-sort={sortKey === c.key ? (sortDir === "asc" ? "ascending" : "descending") : undefined}
                      className={cn("h-9 text-xs font-medium text-stone-500", c.hideOnMobile && "hidden md:table-cell", c.className)}
                    >
                      {c.sortValue ? (
                        <button
                          type="button"
                          className="inline-flex items-center gap-1 rounded-sm hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
                          onClick={() => {
                            if (sortKey === c.key) setSortDir((d) => (d === "asc" ? "desc" : "asc"))
                            else { setSortKey(c.key); setSortDir("asc") }
                          }}
                        >
                          {c.header}
                          <span aria-hidden>{sortKey === c.key ? (sortDir === "asc" ? "↑" : "↓") : "↕"}</span>
                        </button>
                      ) : c.header}
                    </TableHead>
                  ))}
                </TableRow>
              </TableHeader>
              <TableBody>
                {pageRows.map((row, i) => (
                  <TableRow
                    key={row.id || i}
                    tabIndex={onRowClick ? 0 : undefined}
                    role={onRowClick ? "link" : undefined}
                    aria-label={onRowClick ? "Open details" : undefined}
                    className={cn("border-stone-100", onRowClick && "cursor-pointer hover:bg-stone-50 focus:bg-stone-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-emerald-600")}
                    onClick={onRowClick ? () => onRowClick(row) : undefined}
                    onKeyDown={onRowClick ? (e) => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onRowClick(row) } } : undefined}
                  >
                    {columns.map((c) => (
                      <TableCell key={c.key} className={cn("py-2.5 text-sm", c.hideOnMobile && "hidden md:table-cell", c.className)}>
                        {c.render(row)}
                      </TableCell>
                    ))}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        )}
      </div>

      {filtered.length > pageSize && (
        <div className="flex items-center justify-between text-sm text-muted-foreground">
          <span className="tabular-nums">Showing {(safePage - 1) * pageSize + 1}–{Math.min(safePage * pageSize, filtered.length)} of {filtered.length}</span>
          <div className="flex items-center gap-1">
            <Button variant="outline" size="icon" className="h-8 w-8" disabled={safePage <= 1} onClick={() => setPage((p) => p - 1)} aria-label="Previous page">
              <ChevronLeft className="h-4 w-4" />
            </Button>
            <span className="px-2 tabular-nums">{safePage} / {totalPages}</span>
            <Button variant="outline" size="icon" className="h-8 w-8" disabled={safePage >= totalPages} onClick={() => setPage((p) => p + 1)} aria-label="Next page">
              <ChevronRight className="h-4 w-4" />
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}
