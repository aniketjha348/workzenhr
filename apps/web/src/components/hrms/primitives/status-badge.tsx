"use client"
// Status badge — moved from primitives.tsx.
import { statusClass } from "@/lib/client/format"
import { cn } from "@/lib/utils"

export function StatusBadge({ status, label }: { status: string; label?: string }) {
  return (
    <span className={cn("inline-flex items-center rounded-md px-2 py-0.5 text-xs font-medium ring-1 ring-inset", statusClass(status))}>
      {label || status.replace(/_/g, " ")}
    </span>
  )
}
