"use client"
// Status badge — canonical semantic status display primitive.
import { statusClass, statusDotClass, statusLabel } from "@/lib/client/format"
import { cn } from "@/lib/utils"

export function StatusBadge({
  status,
  label,
  className,
  showDot = true,
}: {
  status: string
  label?: string
  className?: string
  showDot?: boolean
}) {
  return (
    <span
      className={cn(
        "inline-flex items-center gap-1.5 rounded-md px-2 py-0.5 text-xs font-medium whitespace-nowrap ring-1 ring-inset",
        statusClass(status),
        className,
      )}
    >
      {showDot && <span aria-hidden="true" className={cn("h-1.5 w-1.5 shrink-0 rounded-full", statusDotClass(status))} />}
      {label ?? statusLabel(status)}
    </span>
  )
}
