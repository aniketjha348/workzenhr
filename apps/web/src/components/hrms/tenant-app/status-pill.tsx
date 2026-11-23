"use client"
import { cn } from "@/lib/utils"

export function StatusPill({ status }: { status: string }) {
  const map: Record<string, string> = {
    PENDING: "bg-amber-50 text-amber-700 ring-amber-600/20", APPROVED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
    REJECTED: "bg-rose-50 text-rose-700 ring-rose-600/20", CANCELLED: "bg-stone-100 text-stone-500 ring-stone-400/20",
    URGENT: "bg-rose-50 text-rose-700 ring-rose-600/20", HIGH: "bg-amber-50 text-amber-700 ring-amber-600/20", NORMAL: "bg-stone-100 text-stone-500 ring-stone-400/20",
  }
  return <span className={cn("inline-flex shrink-0 rounded-md px-2 py-0.5 text-xs font-medium ring-1 ring-inset", map[status] || "bg-stone-100 text-stone-600 ring-stone-400/20")}>{status.replace(/_/g, " ").toLowerCase()}</span>
}
