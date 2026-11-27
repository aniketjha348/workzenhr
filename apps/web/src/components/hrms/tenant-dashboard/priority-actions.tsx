"use client"

import { ArrowRight, CalendarDays, ClipboardCheck, UserCheck, Wallet } from "lucide-react"
import type { LucideIcon } from "lucide-react"
import { EmployeeAvatar } from "@/components/hrms/primitives"

export interface PriorityAction {
  id: string
  icon: LucideIcon
  title: string
  detail: string
  count?: number
  tone?: "emerald" | "amber" | "rose"
  onClick: () => void
}

const TONES: Record<string, string> = {
  emerald: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  amber: "bg-amber-50 text-amber-700 ring-amber-600/20",
  rose: "bg-rose-50 text-rose-700 ring-rose-600/20",
}

export function PriorityActions({ actions }: { actions: PriorityAction[] }) {
  if (actions.length === 0) {
    return (
      <div className="flex flex-col items-center justify-center gap-3 rounded-lg border border-dashed border-border bg-muted/40 p-8 text-center">
        <ClipboardCheck className="h-6 w-6 text-emerald-700" aria-hidden />
        <div>
          <p className="text-sm font-medium text-foreground">You&apos;re all caught up</p>
          <p className="mt-1 text-xs text-muted-foreground">No approvals or pending items need your attention.</p>
        </div>
      </div>
    )
  }

  return (
    <ul className="divide-y divide-stone-100">
      {actions.map((a) => {
        const Icon = a.icon
        return (
          <li key={a.id}>
            <button
              type="button"
              onClick={a.onClick}
              className="group flex w-full items-center gap-3 px-5 py-3.5 text-left transition-colors hover:bg-stone-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-emerald-600"
            >
              <span className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-lg ring-1 ring-inset ${TONES[a.tone || "emerald"]}`}>
                <Icon className="h-4 w-4" aria-hidden />
              </span>
              <span className="min-w-0 flex-1">
                <span className="flex items-center gap-2">
                  <span className="truncate text-sm font-semibold text-stone-900">{a.title}</span>
                  {typeof a.count === "number" && (
                    <span className="shrink-0 rounded-full bg-stone-100 px-2 py-0.5 text-[11px] font-semibold tabular-nums text-stone-600">{a.count}</span>
                  )}
                </span>
                <span className="mt-0.5 block truncate text-xs text-stone-500">{a.detail}</span>
              </span>
              <ArrowRight className="h-4 w-4 shrink-0 text-stone-300 transition-colors group-hover:text-emerald-600" aria-hidden />
            </button>
          </li>
        )
      })}
    </ul>
  )
}

export function LeaveApprovalRow({ name, code, meta, onClick }: { name: string; code: string; meta: string; onClick: () => void }) {
  return (
    <li>
      <button type="button" onClick={onClick} className="flex w-full items-center gap-3 px-5 py-3 text-left transition-colors hover:bg-stone-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-emerald-600">
        <EmployeeAvatar name={name} id={code} size="sm" />
        <span className="min-w-0 flex-1">
          <span className="block truncate text-sm font-medium text-stone-900">{name}</span>
          <span className="block truncate text-xs tabular-nums text-stone-500">{meta}</span>
        </span>
        <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-700">
          Review <ArrowRight className="h-3.5 w-3.5" aria-hidden />
        </span>
      </button>
    </li>
  )
}

export const ACTION_ICONS = { CalendarDays, UserCheck, Wallet }
