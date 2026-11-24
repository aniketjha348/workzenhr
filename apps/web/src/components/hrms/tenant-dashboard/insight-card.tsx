import type { LucideIcon } from "lucide-react"
import { cn } from "@/lib/utils"

export function InsightCard({
  label,
  value,
  hint,
  icon: Icon,
  tone = "default",
  onClick,
}: {
  label: string
  value: string | number
  hint: string
  icon: LucideIcon
  tone?: "default" | "positive" | "warning"
  onClick?: () => void
}) {
  const content = (
    <>
      <div className="flex items-start justify-between gap-3">
        <p className="text-[13px] font-medium text-stone-500">{label}</p>
        <span className={cn(
          "flex h-8 w-8 shrink-0 items-center justify-center rounded-lg ring-1 ring-inset",
          tone === "positive" ? "bg-emerald-50 text-emerald-700 ring-emerald-600/20"
            : tone === "warning" ? "bg-amber-50 text-amber-700 ring-amber-600/20"
              : "bg-stone-100 text-stone-600 ring-stone-200"
        )}>
          <Icon className="h-4 w-4" aria-hidden />
        </span>
      </div>
      <p className="mt-3 text-2xl font-semibold tracking-tight text-stone-900 tabular-nums">{value}</p>
      <p className="mt-1 text-xs text-stone-500">{hint}</p>
    </>
  )

  if (onClick) {
    return (
      <button type="button" onClick={onClick} className="rounded-lg border border-stone-200 bg-white p-4 text-left shadow-none transition-colors hover:border-emerald-300 hover:bg-stone-50/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600 sm:p-5">
        {content}
      </button>
    )
  }
  return <div className="rounded-lg border border-stone-200 bg-white p-4 shadow-none sm:p-5">{content}</div>
}
