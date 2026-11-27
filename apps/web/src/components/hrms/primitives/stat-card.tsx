"use client"
// Stat card — moved from primitives.tsx.
import type { ReactNode } from "react"
import { Card, CardContent } from "@/components/ui/card"
import { cn } from "@/lib/utils"

export function StatCard({ label, value, sub, icon, tone = "default", onClick }: {
  label: string; value: ReactNode; sub?: ReactNode; icon?: ReactNode; tone?: "default" | "positive" | "warning" | "danger"; onClick?: () => void
}) {
  const tones = {
    default: "bg-surface-subtle text-muted-foreground",
    positive: "bg-status-success-subtle text-status-success",
    warning: "bg-status-warning-subtle text-status-warning",
    danger: "bg-status-danger-subtle text-status-danger",
  }
  const content = (
    <CardContent className="flex items-start justify-between gap-3 p-4 sm:p-5">
      <div className="min-w-0">
        <p className="text-[10.5px] font-semibold uppercase tracking-[0.1em] text-muted-foreground">{label}</p>
        <p className="mt-2 text-[26px] leading-none font-semibold tracking-tight text-foreground tabular-nums">{value}</p>
        {sub && <p className="mt-2 text-xs text-muted-foreground">{sub}</p>}
      </div>
      {icon && <div aria-hidden="true" className={cn("flex h-9 w-9 shrink-0 items-center justify-center rounded-lg", tones[tone])}>{icon}</div>}
    </CardContent>
  )

  if (onClick) {
    return (
      <Card className="border-border py-0 shadow-none transition-colors hover:border-stone-300 hover:bg-muted/40 focus-within:ring-2 focus-within:ring-ring dark:hover:border-stone-700">
        <button type="button" onClick={onClick} className="block w-full rounded-lg text-left focus:outline-none" aria-label={`${label}: ${typeof value === "string" || typeof value === "number" ? value : "View details"}`}>
          {content}
        </button>
      </Card>
    )
  }

  return <Card className="border-border py-0 shadow-none">{content}</Card>
}
