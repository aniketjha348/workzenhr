"use client"
// Month-at-a-glance attendance calendar for ESS (works on small screens).
import { cn } from "@/lib/utils"

const STATUS_STYLE: Record<string, string> = {
  PRESENT: "bg-emerald-100 text-emerald-800 ring-emerald-200",
  LATE: "bg-amber-100 text-amber-800 ring-amber-200",
  ABSENT: "bg-rose-100 text-rose-700 ring-rose-200",
  LEAVE: "bg-sky-100 text-sky-800 ring-sky-200",
  HALF_DAY: "bg-violet-100 text-violet-800 ring-violet-200",
  HOLIDAY: "bg-stone-100 text-stone-500 ring-stone-200",
}

const LEGEND: Array<[string, string]> = [
  ["PRESENT", "Present"], ["LATE", "Late"], ["HALF_DAY", "Half-day"], ["LEAVE", "Leave"], ["ABSENT", "Absent"],
]

export function AttendanceCalendar({ days }: { days: Array<{ date: string; status: string }> }) {
  const now = new Date()
  const year = now.getFullYear()
  const month = now.getMonth()
  const daysInMonth = new Date(year, month + 1, 0).getDate()
  // Monday-first offset
  const firstDow = (new Date(year, month, 1).getDay() + 6) % 7
  const byDate = new Map(days.map((d) => [d.date, d.status]))
  const monthLabel = now.toLocaleDateString("en-IN", { month: "long", year: "numeric" })
  const todayStr = now.toISOString().slice(0, 10)

  return (
    <div className="rounded-lg border border-stone-200 bg-white p-5">
      <div className="mb-3 flex items-center justify-between">
        <h3 className="text-sm font-semibold">My attendance — {monthLabel}</h3>
        <div className="hidden flex-wrap gap-2 sm:flex">
          {LEGEND.map(([k, label]) => (
            <span key={k} className="inline-flex items-center gap-1 text-[10px] text-stone-500">
              <span className={cn("h-2.5 w-2.5 rounded-sm ring-1 ring-inset", STATUS_STYLE[k])} />{label}
            </span>
          ))}
        </div>
      </div>
      <div className="grid grid-cols-7 gap-1 text-center text-[10px] font-medium text-stone-400">
        {["Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"].map((d) => <div key={d} className="py-1">{d}</div>)}
      </div>
      <div className="grid grid-cols-7 gap-1">
        {Array.from({ length: firstDow }).map((_, i) => <div key={`pad-${i}`} />)}
        {Array.from({ length: daysInMonth }).map((_, i) => {
          const day = i + 1
          const dateStr = `${year}-${String(month + 1).padStart(2, "0")}-${String(day).padStart(2, "0")}`
          const status = byDate.get(dateStr)
          const dow = (firstDow + i) % 7
          const isWeekend = dow >= 5
          const isToday = dateStr === todayStr
          const isFuture = dateStr > todayStr
          return (
            <div
              key={day}
              title={status ? `${dateStr}: ${status.replace(/_/g, " ")}` : dateStr}
              className={cn(
                "flex aspect-square items-center justify-center rounded-md text-[11px] font-medium tabular-nums ring-1 ring-inset sm:text-xs",
                status ? STATUS_STYLE[status] || "bg-stone-50 text-stone-500 ring-stone-200"
                  : isFuture ? "bg-white text-stone-300 ring-stone-100"
                  : isWeekend ? "bg-stone-50 text-stone-400 ring-stone-100"
                  : "bg-white text-stone-400 ring-stone-200",
                isToday && "ring-2 ring-emerald-600",
              )}
            >
              {day}
            </div>
          )
        })}
      </div>
      <div className="mt-3 flex flex-wrap gap-2 sm:hidden">
        {LEGEND.map(([k, label]) => (
          <span key={k} className="inline-flex items-center gap-1 text-[10px] text-stone-500">
            <span className={cn("h-2.5 w-2.5 rounded-sm ring-1 ring-inset", STATUS_STYLE[k])} />{label}
          </span>
        ))}
      </div>
    </div>
  )
}
