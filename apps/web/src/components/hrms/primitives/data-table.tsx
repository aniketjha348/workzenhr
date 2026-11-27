"use client"
// Data table (client-side search / filter / sort / pagination) — moved from primitives.tsx.
import { useMemo, useState, type ReactNode } from "react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { ArrowDown, ArrowUp, ArrowUpDown, ChevronLeft, ChevronRight, Search, X } from "lucide-react"
import { cn } from "@/lib/utils"
import { EmptyState, ErrorState, LoadingRows } from "./states"

export interface Column<T> {
  key: string
  header: string
  render: (row: T) => ReactNode
  sortValue?: (row: T) => string | number
  className?: string
  hideOnMobile?: boolean
}

export interface ServerTableControl {
  total: number
  page: number
  pageSize: number
  search: string
  onSearchChange: (value: string) => void
  filterValues: Record<string, string>
  onFilterChange: (key: string, value: string) => void
  onPageChange: (page: number) => void
}

export interface TableFilter<T = unknown> {
  key: string
  label: string
  options: { value: string; label: string }[]
  /** Extract the comparable value when the field is not a primitive (e.g. department.name). */
  filterValue?: (row: T) => string
}

const PLURALS: Record<string, string> = {
  status: "statuses",
  category: "categories",
  department: "departments",
  role: "roles",
  type: "types",
  stage: "stages",
}

function pluralizeFilterLabel(label: string): string {
  const lower = label.trim().toLowerCase()
  if (PLURALS[lower]) return PLURALS[lower]
  if (/(?:s|x|z|ch|sh)$/.test(lower)) return lower.endsWith("es") || lower.endsWith("s") ? lower : `${lower}es`
  if (/[^aeiou]y$/.test(lower)) return `${lower.slice(0, -1)}ies`
  return `${lower}s`
}

function isInteractiveTarget(target: EventTarget | null, currentTarget: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement) || target === currentTarget) return false
  const interactive = target.closest("button, a, input, select, textarea, [role='button'], [role='combobox'], [role='link']")
  return Boolean(interactive && interactive !== currentTarget)
}

export function DataTable<T extends { id?: string }>({ columns, rows, loading, error, onRetry, searchKeys, filters, pageSize = 10, toolbar, onRowClick, searchLabel = "Search table", rowAriaLabel, server, emptyTitle = "Nothing here yet", emptyDescription, emptyAction }: {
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
  /** Accessible name for the search input; pass a distinct name when a page has multiple tables. */
  searchLabel?: string
  /** Accessible name for a clickable row. Defaults to the first cell's text. */
  rowAriaLabel?: (row: T) => string
  /** When present the caller owns filtering/paging; rows are already one page. */
  server?: ServerTableControl
  emptyTitle?: string
  emptyDescription?: string
  emptyAction?: ReactNode
}) {
  const [search, setSearch] = useState("")
  const [filterVals, setFilterVals] = useState<Record<string, string>>({})
  const [sortKey, setSortKey] = useState<string | null>(null)
  const [sortDir, setSortDir] = useState<"asc" | "desc">("asc")
  const [page, setPage] = useState(1)
  const activeSearch = server ? server.search : search
  const activeFilters = server ? server.filterValues : filterVals
  const doSearch = (v: string) => {
    if (server) server.onSearchChange(v)
    else { setSearch(v); setPage(1) }
  }
  const doFilter = (key: string, v: string) => {
    if (server) server.onFilterChange(key, v)
    else { setFilterVals((prev) => ({ ...prev, [key]: v })); setPage(1) }
  }
  const hasActiveFilters = activeSearch.trim().length > 0 || Object.values(activeFilters).some((v) => v && v !== "ALL")
  const resetAllFilters = () => {
    if (server) {
      server.onSearchChange("")
      filters?.forEach((f) => server.onFilterChange(f.key, "ALL"))
      return
    }
    setSearch(""); setFilterVals({}); setPage(1)
  }

  const filtered = useMemo(() => {
    if (server) return rows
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
  }, [rows, search, filterVals, sortKey, sortDir, columns, searchKeys, filters, server])

  const effectivePageSize = server ? server.pageSize : pageSize
  const rowCount = server ? server.total : filtered.length
  const totalPages = Math.max(1, Math.ceil(rowCount / effectivePageSize))
  const safePage = server ? Math.min(server.page, totalPages) : Math.min(page, totalPages)
  const pageRows = server ? rows : filtered.slice((safePage - 1) * effectivePageSize, safePage * effectivePageSize)

  if (error) return <ErrorState message={error} onRetry={onRetry} />

  return (
    <div className="space-y-3">
      {(searchKeys || filters || toolbar || server) && (
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex flex-1 flex-wrap items-center gap-2">
            {(searchKeys || server) && (
              <div className="relative w-full max-w-xs">
                <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
                <Input
                  value={activeSearch}
                  onChange={(e) => doSearch(e.target.value)}
                  placeholder="Search…"
                  className={cn("h-9 border-border bg-card pl-8", activeSearch && "pr-8")}
                  aria-label={searchLabel}
                />
                {activeSearch && (
                  <button
                    type="button"
                    onClick={() => doSearch("")}
                    aria-label="Clear search"
                    className="absolute right-1.5 top-1/2 inline-flex h-6 w-6 -translate-y-1/2 items-center justify-center rounded-sm text-muted-foreground hover:bg-muted hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  >
                    <X className="h-3.5 w-3.5" aria-hidden="true" />
                  </button>
                )}
              </div>
            )}
            {filters?.map((f) => (
              <Select key={f.key} value={activeFilters[f.key] || "ALL"} onValueChange={(v) => doFilter(f.key, v)}>
                <SelectTrigger className="h-9 w-auto min-w-[130px] border-border bg-card" aria-label={f.label}>
                  <SelectValue placeholder={f.label} />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="ALL">All {pluralizeFilterLabel(f.label)}</SelectItem>
                  {f.options.map((o) => <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>)}
                </SelectContent>
              </Select>
            ))}
            {hasActiveFilters && (
              <Button type="button" variant="ghost" size="sm" onClick={resetAllFilters} className="h-9 text-xs text-muted-foreground hover:text-foreground">
                Clear filters
              </Button>
            )}
          </div>
          {toolbar && <div className="flex items-center gap-2">{toolbar}</div>}
        </div>
      )}

      <div className="overflow-hidden rounded-lg border border-border bg-card">
        {loading ? (
          <div className="p-4"><LoadingRows rows={6} /></div>
        ) : pageRows.length === 0 ? (
          <div className="p-2">
            {rows.length > 0 && hasActiveFilters ? (
              <EmptyState
                title="No matching results"
                description="Try adjusting your search or filter criteria."
                action={<Button variant="outline" size="sm" onClick={resetAllFilters}>Reset filters</Button>}
              />
            ) : (
              <EmptyState title={emptyTitle} description={emptyDescription} action={emptyAction} />
            )}
          </div>
        ) : (
          <div className="max-h-[70vh] overflow-auto">
            <Table>
              <TableHeader className="sticky top-0 z-10 bg-muted/50">
                <TableRow className="border-border bg-muted/50 hover:bg-muted/50">
                  {columns.map((c) => (
                    <TableHead
                      key={c.key}
                      aria-sort={sortKey === c.key ? (sortDir === "asc" ? "ascending" : "descending") : undefined}
                      className={cn("h-9 text-xs font-medium text-muted-foreground", c.hideOnMobile && "hidden md:table-cell", c.className)}
                    >
                      {c.sortValue && !server ? (
                        <button
                          type="button"
                          className="inline-flex items-center gap-1 rounded-sm hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                          onClick={() => {
                            if (sortKey === c.key) setSortDir((d) => (d === "asc" ? "desc" : "asc"))
                            else { setSortKey(c.key); setSortDir("asc") }
                          }}
                        >
                          {c.header}
                          {sortKey === c.key ? (
                            sortDir === "asc" ? <ArrowUp className="h-3.5 w-3.5" aria-hidden="true" /> : <ArrowDown className="h-3.5 w-3.5" aria-hidden="true" />
                          ) : (
                            <ArrowUpDown className="h-3 w-3 opacity-60" aria-hidden="true" />
                          )}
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
                    role={onRowClick ? "button" : undefined}
                    aria-label={onRowClick ? (rowAriaLabel ? rowAriaLabel(row) : "Open record") : undefined}
                    data-clickable={onRowClick ? "true" : undefined}
                    className={cn("border-border/60", onRowClick && "cursor-pointer hover:bg-muted/40 focus-visible:bg-muted/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring")}
                    onClick={onRowClick ? (e) => {
                      if (isInteractiveTarget(e.target, e.currentTarget)) return
                      onRowClick(row)
                    } : undefined}
                    onKeyDown={onRowClick ? (e) => {
                      if (e.target !== e.currentTarget) return
                      if (e.key === "Enter" || e.key === " ") {
                        e.preventDefault()
                        onRowClick(row)
                      }
                    } : undefined}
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

      {rowCount > effectivePageSize && (
        <div className="flex items-center justify-between text-sm text-muted-foreground">
          <span className="tabular-nums">Showing {(safePage - 1) * effectivePageSize + 1}–{Math.min(safePage * effectivePageSize, rowCount)} of {rowCount}</span>
          <div className="flex items-center gap-1">
            <Button variant="outline" size="icon" className="h-8 w-8" disabled={safePage <= 1} onClick={() => server ? server.onPageChange(safePage - 1) : setPage((p) => p - 1)} aria-label="Previous page">
              <ChevronLeft className="h-4 w-4" aria-hidden="true" />
            </Button>
            <span className="px-2 tabular-nums">{safePage} / {totalPages}</span>
            <Button variant="outline" size="icon" className="h-8 w-8" disabled={safePage >= totalPages} onClick={() => server ? server.onPageChange(safePage + 1) : setPage((p) => p + 1)} aria-label="Next page">
              <ChevronRight className="h-4 w-4" aria-hidden="true" />
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}
