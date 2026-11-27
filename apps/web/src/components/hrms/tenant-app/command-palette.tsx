"use client"

import { useEffect, useMemo, useRef, useState } from "react"
import { Search, User, X } from "lucide-react"
import type { LucideIcon } from "lucide-react"
import { api } from "@/lib/client/api"
import { cn } from "@/lib/utils"
import { Panel } from "@/components/hrms/primitives"

export interface CommandItem {
  key: string
  label: string
  group: string
  icon: LucideIcon
}

interface EmployeeOption {
  id: string
  firstName: string
  lastName: string
  employeeCode: string
}

export function CommandPalette({ open, onClose, items, onSelect, canSearchEmployees = false }: {
  open: boolean
  onClose: () => void
  items: CommandItem[]
  onSelect: (key: string) => void
  canSearchEmployees?: boolean
}) {
  const [query, setQuery] = useState("")
  const [active, setActive] = useState(0)
  const [empResults, setEmpResults] = useState<CommandItem[]>([])
  const inputRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    if (!open) { queueMicrotask(() => { setQuery(""); setActive(0); setEmpResults([]) }); return }
    const trigger = document.activeElement as HTMLElement | null
    inputRef.current?.focus()
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") { onClose(); return }
      if (e.key !== "Tab") return
      const dialog = document.querySelector<HTMLElement>("[role='dialog'][aria-label='Search workspace']")
      const focusables = dialog?.querySelectorAll<HTMLElement>("button, a[href], input, [tabindex]:not([tabindex='-1'])")
      if (!focusables || focusables.length === 0) return
      const first = focusables[0], last = focusables[focusables.length - 1]
      if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus() }
      else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus() }
    }
    window.addEventListener("keydown", onKey)
    return () => { window.removeEventListener("keydown", onKey); trigger?.focus?.() }
  }, [open, onClose])

  useEffect(() => {
    if (!open || !canSearchEmployees) return
    const q = query.trim()
    if (q.length < 2) {
      queueMicrotask(() => setEmpResults([]))
      return
    }
    let cancelled = false
    const timer = setTimeout(() => {
      api<{ employees: EmployeeOption[] }>(`/api/v1/tenant/employees/options?q=${encodeURIComponent(q)}&limit=5`)
        .then((res) => {
          if (cancelled) return
          setEmpResults((res.employees || []).map((e) => ({
            key: `employees/${e.id}`,
            label: `${e.firstName} ${e.lastName}`,
            group: `Employee - ${e.employeeCode}`,
            icon: User,
          })))
        })
        .catch(() => { if (!cancelled) setEmpResults([]) })
    }, 200)
    return () => { cancelled = true; clearTimeout(timer) }
  }, [open, query, canSearchEmployees])

  const results = useMemo(() => {
    const q = query.trim().toLowerCase()
    const navMatches = !q
      ? items.slice(0, 12)
      : items.filter((i) => `${i.label} ${i.group}`.toLowerCase().includes(q)).slice(0, 8)
    return [...navMatches, ...empResults]
  }, [items, query, empResults])

  const select = (key: string) => { onSelect(key); onClose() }
  const onInputKey = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === "ArrowDown") {
      e.preventDefault()
      setActive((i) => (results.length ? (i + 1) % results.length : 0))
    } else if (e.key === "ArrowUp") {
      e.preventDefault()
      setActive((i) => (results.length ? (i - 1 + results.length) % results.length : 0))
    } else if (e.key === "Enter") {
      e.preventDefault()
      const item = results[active]
      if (item) select(item.key)
    }
  }

  if (!open) return null

  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center bg-stone-950/40 p-4 pt-[12vh]" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose() }}>
      <Panel role="dialog" aria-modal="true" aria-label="Search workspace" className="w-full max-w-lg overflow-hidden shadow-xl">
        <div className="flex items-center gap-2 border-b border-stone-200 px-4">
          <Search className="h-4 w-4 text-stone-400" aria-hidden />
          <input
            ref={inputRef}
            autoFocus
            value={query}
            onChange={(e) => { setQuery(e.target.value); setActive(0) }}
            onKeyDown={onInputKey}
            placeholder={canSearchEmployees ? "Search pages or employees..." : "Search pages..."}
            aria-label="Search workspace"
            aria-activedescendant={results[active] ? `command-item-${results[active].key}` : undefined}
            role="combobox"
            aria-expanded
            aria-controls="command-results"
            className="h-12 flex-1 bg-transparent text-sm text-stone-900 outline-none placeholder:text-stone-400"
          />
          <button onClick={onClose} aria-label="Close search" className="rounded p-1 text-stone-400 hover:bg-stone-100"><X className="h-4 w-4" aria-hidden /></button>
        </div>
        <div id="command-results" role="listbox" aria-label="Workspace pages" className="max-h-80 overflow-y-auto p-2">
          {results.length === 0 ? (
            <p className="px-3 py-8 text-center text-sm text-stone-500">No matches for &ldquo;{query}&rdquo;</p>
          ) : results.map((item, i) => {
            const Icon = item.icon
            return (
              <button
                key={item.key}
                id={`command-item-${item.key}`}
                role="option"
                aria-selected={i === active}
                tabIndex={-1}
                onMouseEnter={() => setActive(i)}
                onClick={() => select(item.key)}
                className={cn("flex w-full items-center gap-3 rounded-md px-3 py-2 text-left transition-colors", i === active ? "bg-stone-100 ring-1 ring-emerald-600" : "hover:bg-stone-100")}
              >
                <span className="flex h-8 w-8 items-center justify-center rounded-md bg-stone-100 text-stone-600"><Icon className="h-4 w-4" aria-hidden /></span>
                <span className="min-w-0 flex-1"><span className="block truncate text-sm font-medium text-stone-900">{item.label}</span><span className="block text-xs text-stone-500">{item.group}</span></span>
              </button>
            )
          })}
        </div>
        <div className="border-t border-stone-100 px-4 py-2 text-[11px] text-stone-400">Up/Down to navigate - Enter to open - Esc to close</div>
      </Panel>
    </div>
  )
}
