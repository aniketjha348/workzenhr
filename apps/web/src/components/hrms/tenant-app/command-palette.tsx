"use client"

import { useEffect, useMemo, useState } from "react"
import { Search, X } from "lucide-react"
import type { LucideIcon } from "lucide-react"
import { cn } from "@/lib/utils"

export interface CommandItem {
  key: string
  label: string
  group: string
  icon: LucideIcon
}

export function CommandPalette({ open, onClose, items, onSelect }: {
  open: boolean
  onClose: () => void
  items: CommandItem[]
  onSelect: (key: string) => void
}) {
  const [query, setQuery] = useState("")

  useEffect(() => {
    if (!open) { queueMicrotask(() => setQuery("")); return }
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") onClose() }
    window.addEventListener("keydown", onKey)
    return () => window.removeEventListener("keydown", onKey)
  }, [open, onClose])

  const results = useMemo(() => {
    const q = query.trim().toLowerCase()
    if (!q) return items.slice(0, 8)
    return items.filter((i) => `${i.label} ${i.group}`.toLowerCase().includes(q)).slice(0, 8)
  }, [items, query])

  if (!open) return null

  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center bg-stone-950/40 p-4 pt-[12vh]" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose() }}>
      <div role="dialog" aria-modal="true" aria-label="Search workspace" className="w-full max-w-lg overflow-hidden rounded-lg border border-stone-200 bg-white shadow-xl">
        <div className="flex items-center gap-2 border-b border-stone-200 px-4">
          <Search className="h-4 w-4 text-stone-400" aria-hidden />
          <input
            autoFocus
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search modules, pages, actions..."
            aria-label="Search workspace"
            className="h-12 flex-1 bg-transparent text-sm text-stone-900 outline-none placeholder:text-stone-400"
          />
          <button onClick={onClose} aria-label="Close search" className="rounded p-1 text-stone-400 hover:bg-stone-100"><X className="h-4 w-4" aria-hidden /></button>
        </div>
        <div className="max-h-80 overflow-y-auto p-2">
          {results.length === 0 ? (
            <p className="px-3 py-8 text-center text-sm text-stone-500">No matches for &ldquo;{query}&rdquo;</p>
          ) : results.map((item) => {
            const Icon = item.icon
            return (
              <button key={item.key} onClick={() => { onSelect(item.key); onClose() }} className={cn("flex w-full items-center gap-3 rounded-md px-3 py-2 text-left transition-colors hover:bg-stone-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600")}>
                <span className="flex h-8 w-8 items-center justify-center rounded-md bg-stone-100 text-stone-600"><Icon className="h-4 w-4" aria-hidden /></span>
                <span className="min-w-0 flex-1"><span className="block truncate text-sm font-medium text-stone-900">{item.label}</span><span className="block text-xs text-stone-500">{item.group}</span></span>
              </button>
            )
          })}
        </div>
        <div className="border-t border-stone-100 px-4 py-2 text-[11px] text-stone-400">Press Esc to close · Ctrl/⌘ K to open</div>
      </div>
    </div>
  )
}
