"use client"
// Shared HRMS UI primitives — data table, page header, stat cards, states,
// and the scroll-reveal wrapper (CSS-only, zero animation-library payload).
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from "react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Card, CardContent } from "@/components/ui/card"
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Skeleton } from "@/components/ui/skeleton"
import { AlertTriangle, ChevronLeft, ChevronRight, Inbox, Search } from "lucide-react"
import { avatarColor, initials, statusClass } from "@/lib/client/format"
import { cn } from "@/lib/utils"

// ---------- Page header with breadcrumbs ----------
export function PageHeader({ title, description, breadcrumbs, actions }: { title: string; description?: string; breadcrumbs?: string[]; actions?: ReactNode }) {
  return (
    <div className="flex flex-col gap-3 pb-5 sm:flex-row sm:items-start sm:justify-between">
      <div className="min-w-0">
        {breadcrumbs && breadcrumbs.length > 0 && (
          <nav aria-label="Breadcrumb" className="mb-1.5 flex items-center gap-1 text-xs text-muted-foreground">
            {breadcrumbs.map((b, i) => (
              <span key={i} className="flex items-center gap-1">
                {i > 0 && <span className="text-stone-300">/</span>}
                <span>{b}</span>
              </span>
            ))}
          </nav>
        )}
        <h1 className="text-balance text-xl font-semibold tracking-tight text-stone-900">{title}</h1>
        {description && <p className="mt-1 text-sm text-muted-foreground">{description}</p>}
      </div>
      {actions && <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>}
    </div>
  )
}

// ---------- Scroll-in reveal (CSS-only; no animation library) ----------
// Fades content in with a slight rise the first time it enters the viewport.
// Respects prefers-reduced-motion (renders immediately, no transition) and
// degrades to visible when IntersectionObserver is unavailable.
export function Reveal({ children, className, delayMs = 0 }: { children: ReactNode; className?: string; delayMs?: number }) {
  const ref = useRef<HTMLDivElement | null>(null)
  const [shown, setShown] = useState(false)

  useEffect(() => {
    const el = ref.current
    if (!el) return
    // Ancient browsers without IntersectionObserver: reveal directly (DOM write,
    // no setState — avoids the effect-setState cascading-render lint rule).
    if (typeof IntersectionObserver === "undefined") {
      el.style.opacity = "1"
      el.style.translate = "none"
      return
    }
    const io = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) {
          setShown(true)
          io.disconnect()
        }
      },
      { rootMargin: "0px 0px -8% 0px" },
    )
    io.observe(el)
    return () => io.disconnect()
  }, [])

  // prefers-reduced-motion is handled purely in CSS (instant + fully visible).
  return (
    <div
      ref={ref}
      className={cn(
        "transition-[opacity,translate] duration-500 ease-out motion-reduce:translate-y-0 motion-reduce:opacity-100 motion-reduce:transition-none",
        shown ? "translate-y-0 opacity-100" : "translate-y-2 opacity-0",
        className,
      )}
      style={delayMs > 0 ? { transitionDelay: `${delayMs}ms` } : undefined}
    >
      {children}
    </div>
  )
}

// ---------- Stat card ----------
export function StatCard({ label, value, sub, icon, tone = "default", onClick }: {
  label: string; value: ReactNode; sub?: ReactNode; icon?: ReactNode; tone?: "default" | "positive" | "warning" | "danger"; onClick?: () => void
}) {
  const tones = {
    default: "bg-stone-100 text-stone-600",
    positive: "bg-emerald-50 text-emerald-700",
    warning: "bg-amber-50 text-amber-700",
    danger: "bg-rose-50 text-rose-700",
  }
  return (
    <Card
      className={cn("border-stone-200 shadow-none transition-colors", onClick && "cursor-pointer hover:border-stone-300 hover:bg-stone-50")}
      onClick={onClick}
    >
      <CardContent className="flex items-start justify-between gap-3 p-4 sm:p-5">
        <div className="min-w-0">
          <p className="text-[13px] font-medium text-muted-foreground">{label}</p>
          <p className="mt-1.5 text-2xl font-semibold tracking-tight text-stone-900 tabular-nums">{value}</p>
          {sub && <p className="mt-1 text-xs text-muted-foreground">{sub}</p>}
        </div>
        {icon && <div className={cn("flex h-9 w-9 shrink-0 items-center justify-center rounded-lg", tones[tone])}>{icon}</div>}
      </CardContent>
    </Card>
  )
}

// ---------- Status badge ----------
export function StatusBadge({ status, label }: { status: string; label?: string }) {
  return (
    <span className={cn("inline-flex items-center rounded-md px-2 py-0.5 text-xs font-medium ring-1 ring-inset", statusClass(status))}>
      {label || status.replace(/_/g, " ")}
    </span>
  )
}

// ---------- Avatar ----------
export function EmployeeAvatar({ name, id, size = "md" }: { name: string; id?: string; size?: "sm" | "md" | "lg" }) {
  const sizes = { sm: "h-7 w-7 text-[10px]", md: "h-9 w-9 text-xs", lg: "h-12 w-12 text-sm" }
  return (
    <span aria-hidden className={cn("flex shrink-0 items-center justify-center rounded-full font-medium text-white", sizes[size], avatarColor(id || name))}>
      {initials(name)}
    </span>
  )
}

// ---------- States ----------
export function EmptyState({ title, description, action, icon }: { title: string; description?: string; action?: ReactNode; icon?: ReactNode }) {
  return (
    <div className="flex flex-col items-center justify-center gap-3 rounded-lg border border-dashed border-stone-200 bg-stone-50/50 px-6 py-14 text-center">
      <div className="flex h-11 w-11 items-center justify-center rounded-full bg-white text-stone-400 ring-1 ring-stone-200">{icon || <Inbox className="h-5 w-5" />}</div>
      <div>
        <p className="text-sm font-medium text-stone-900">{title}</p>
        {description && <p className="mt-1 max-w-sm text-sm text-muted-foreground">{description}</p>}
      </div>
      {action}
    </div>
  )
}

export function ErrorState({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div className="flex flex-col items-center justify-center gap-3 rounded-lg border border-rose-100 bg-rose-50/50 px-6 py-12 text-center">
      <AlertTriangle className="h-5 w-5 text-rose-500" />
      <p className="text-sm font-medium text-rose-900">{message}</p>
      {onRetry && <Button variant="outline" size="sm" onClick={onRetry}>Try again</Button>}
    </div>
  )
}

export function LoadingRows({ rows = 5 }: { rows?: number }) {
  return (
    <div className="space-y-2 p-1">
      {Array.from({ length: rows }).map((_, i) => <Skeleton key={i} className="h-11 w-full" />)}
    </div>
  )
}

// ---------- Data table (client-side search / filter / sort / pagination) ----------
export interface Column<T> {
  key: string
  header: string
  render: (row: T) => ReactNode
  sortValue?: (row: T) => string | number
  className?: string
  hideOnMobile?: boolean
}

export interface TableFilter { key: string; label: string; options: { value: string; label: string }[] }

export function DataTable<T extends { id?: string }>({ columns, rows, loading, error, onRetry, searchKeys, filters, pageSize = 10, toolbar, onRowClick, emptyTitle = "Nothing here yet", emptyDescription, emptyAction }: {
  columns: Column<T>[]
  rows: T[]
  loading?: boolean
  error?: string | null
  onRetry?: () => void
  searchKeys?: (row: T) => string
  filters?: TableFilter[]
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
      if (v && v !== "ALL") out = out.filter((r) => String((r as Record<string, unknown>)[k] ?? "") === v)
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
  }, [rows, search, filterVals, sortKey, sortDir, columns, searchKeys])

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
                      className={cn("h-9 text-xs font-medium text-stone-500", c.hideOnMobile && "hidden md:table-cell", c.sortValue && "cursor-pointer select-none hover:text-stone-900", c.className)}
                      onClick={c.sortValue ? () => {
                        if (sortKey === c.key) setSortDir((d) => (d === "asc" ? "desc" : "asc"))
                        else { setSortKey(c.key); setSortDir("asc") }
                      } : undefined}
                    >
                      {c.header}
                      {sortKey === c.key && <span className="ml-1">{sortDir === "asc" ? "↑" : "↓"}</span>}
                    </TableHead>
                  ))}
                </TableRow>
              </TableHeader>
              <TableBody>
                {pageRows.map((row, i) => (
                  <TableRow
                    key={row.id || i}
                    className={cn("border-stone-100", onRowClick && "cursor-pointer")}
                    onClick={onRowClick ? () => onRowClick(row) : undefined}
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

// ---------- Confirm dialog ----------
export function ConfirmDialog({ open, onOpenChange, title, description, confirmLabel = "Confirm", destructive, onConfirm, loading }: {
  open: boolean; onOpenChange: (v: boolean) => void; title: string; description?: string
  confirmLabel?: string; destructive?: boolean; onConfirm: () => void; loading?: boolean
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
          {description && <DialogDescription>{description}</DialogDescription>}
        </DialogHeader>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={loading}>Cancel</Button>
          <Button variant={destructive ? "destructive" : "default"} onClick={onConfirm} disabled={loading}>{loading ? "Working…" : confirmLabel}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
