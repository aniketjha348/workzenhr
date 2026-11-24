"use client"
import { useState } from "react"
import { toast } from "sonner"
import { useApi, mutate } from "@/lib/client/api"
import { Button } from "@/components/ui/button"
import { PageHeader, StatCard, ErrorState } from "@/components/hrms/primitives"
import { fmtDate, periodLabel } from "@/lib/client/format"
import { StatusPill } from "./status-pill"
import { AttendanceCalendar } from "./attendance-calendar"

// ---------------- ESS dashboard (employee self-service) ----------------
export function EssDashboard({ go }: { go: (r: string) => void }) {
  const { data, loading, error, refresh } = useApi<{
    employee: { firstName: string; lastName: string; employeeCode: string; designation: { title: string } | null; department: { name: string } | null; manager: { firstName: string; lastName: string } | null; joiningDate: string; workLocation: string | null }
    todayAttendance: { checkInAt: string | null; checkOutAt: string | null; status: string } | null
    attendanceThisMonth: { present: number; absent: number; leave: number; late: number }
    attendanceDays: Array<{ date: string; status: string }>
    balances: Array<{ id: string; entitled: number; used: number; leaveType: { name: string; code: string } }>
    leaveRequests: Array<{ id: string; startDate: string; endDate: string; days: number; status: string; leaveType: { name: string } }>
    payslips: Array<{ id: string; payrollRunId: string; netPay: number; payrollRun: { period: string; status: string } }>
    announcements: Array<{ id: string; title: string; body: string; priority: string; publishedAt: string | null }>
    upcomingHolidays: Array<{ id: string; name: string; date: string; type: string }>
    goals: Array<{ id: string; title: string; progress: number; status: string }>
  }>("/api/v1/tenant/ess")
  const [busy, setBusy] = useState(false)

  const punch = async (action: "check-in" | "check-out") => {
    setBusy(true)
    try {
      // Best-effort GPS: mobile browsers attach location to the punch; denial
      // or timeout falls back to a plain WEB punch (never blocks check-in).
      let loc: { latitude: number; longitude: number; accuracy: number } | null = null
      if (typeof navigator !== "undefined" && navigator.geolocation) {
        loc = await new Promise((resolve) => {
          const timer = setTimeout(() => resolve(null), 3000)
          navigator.geolocation.getCurrentPosition(
            (pos) => { clearTimeout(timer); resolve({ latitude: pos.coords.latitude, longitude: pos.coords.longitude, accuracy: pos.coords.accuracy }) },
            () => { clearTimeout(timer); resolve(null) },
            { timeout: 2500, maximumAge: 60000 },
          )
        })
      }
      const res = await mutate<{ message: string }>("/api/v1/tenant/attendance/check-in", "POST", {
        action,
        method: loc ? "MOBILE_GPS" : "WEB",
        ...(loc || {}),
      })
      toast.success(res.message)
      refresh()
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Failed")
    } finally {
      setBusy(false)
    }
  }

  if (loading) return (
    <div className="mx-auto max-w-5xl animate-pulse space-y-5">
      <div className="h-16 rounded-lg bg-stone-100" />
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">{[1, 2, 3, 4].map((i) => <div key={i} className="h-28 rounded-lg bg-stone-100" />)}</div>
      <div className="grid gap-4 lg:grid-cols-2">{[1, 2].map((i) => <div key={i} className="h-64 rounded-lg bg-stone-100" />)}</div>
    </div>
  )
  if (error || !data) return <ErrorState message={error || "Could not load your workspace"} onRetry={refresh} />

  const e = data.employee
  const t = data.todayAttendance
  const clockedIn = t?.checkInAt && !t?.checkOutAt
  const hour = new Date().getHours()
  return (
    <div className="mx-auto max-w-5xl space-y-5">
      {/* greeting + punch actions */}
      <PageHeader
        title={`Good ${hour < 12 ? "morning" : hour < 17 ? "afternoon" : "evening"}, ${e.firstName}`}
        description={`${e.designation?.title || "—"}, ${e.department?.name || "—"}${e.manager ? `, reporting to ${e.manager.firstName} ${e.manager.lastName}` : ""}`}
        actions={(
          <div className="flex flex-col items-start gap-2 sm:items-end">
            <p className="text-[13px] tabular-nums text-stone-500">
              {t?.checkInAt ? `Checked in ${t.checkInAt}` : "Not checked in"}{t?.checkOutAt ? `, out ${t.checkOutAt}` : clockedIn ? ", on the clock" : ""}
            </p>
            {!t?.checkInAt && <Button onClick={() => punch("check-in")} disabled={busy} className="bg-emerald-700 hover:bg-emerald-800">Check in</Button>}
            {clockedIn && <Button variant="outline" onClick={() => punch("check-out")} disabled={busy} className="border-stone-300">Check out</Button>}
            {t?.checkOutAt && <Button variant="outline" disabled className="border-stone-200 text-stone-400">Day complete</Button>}
          </div>
        )}
      />

      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <StatCard label="Present (30d)" value={data.attendanceThisMonth.present} />
        <StatCard label="Late (30d)" value={data.attendanceThisMonth.late} />
        <StatCard label="On leave (30d)" value={data.attendanceThisMonth.leave} />
        <StatCard label="Absent (30d)" value={data.attendanceThisMonth.absent} />
      </div>

      {/* This month at a glance — mobile-friendly attendance calendar */}
      <AttendanceCalendar days={data.attendanceDays || []} />

      <div className="grid gap-4 lg:grid-cols-2">
        {/* balances */}
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <div className="mb-3 flex items-center justify-between">
            <h3 className="text-sm font-semibold">Leave balances</h3>
            <button onClick={() => go("leave")} className="text-xs font-medium text-emerald-700 hover:underline">Apply for leave</button>
          </div>
          <div className="space-y-2.5">
            {data.balances.map((b) => {
              const remaining = Math.max(0, b.entitled - b.used)
              const pct = b.entitled > 0 ? Math.min(100, (remaining / b.entitled) * 100) : 0
              return (
                <div key={b.id}>
                  <div className="flex items-center justify-between gap-3 text-sm"><span className="truncate">{b.leaveType.name}</span><span className="shrink-0 text-xs tabular-nums text-stone-500">{remaining} of {b.entitled} left</span></div>
                  <div className="mt-1.5 h-1.5 rounded-full bg-stone-100"><div className="h-1.5 rounded-full bg-emerald-600" style={{ width: `${pct}%` }} /></div>
                </div>
              )
            })}
            {data.balances.length === 0 && <p className="text-sm text-stone-500">No balances configured yet.</p>}
          </div>
        </div>

        {/* my requests + payslips */}
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <h3 className="mb-2 text-sm font-semibold">My recent requests</h3>
          <ul className="divide-y divide-stone-100">
            {data.leaveRequests.slice(0, 3).map((r) => (
              <li key={r.id} className="flex items-center justify-between gap-3 py-2.5">
                <div className="min-w-0">
                  <p className="truncate text-sm">{r.leaveType.name}, <span className="tabular-nums">{r.days}d</span></p>
                  <p className="text-xs text-stone-500">from {fmtDate(r.startDate)}</p>
                </div>
                <StatusPill status={r.status} />
              </li>
            ))}
            {data.leaveRequests.length === 0 && <li className="py-2 text-sm text-stone-500">No requests yet</li>}
          </ul>
          <h3 className="mb-2 mt-5 text-sm font-semibold">Published Payslips</h3>
          <ul className="divide-y divide-stone-100">
            {data.payslips.slice(0, 3).map((p) => (
              <li key={p.id}>
                <button onClick={() => go(`payroll/payslip/${p.payrollRunId}/${p.id}`)} className="flex w-full items-center justify-between gap-3 py-2.5 text-left text-sm transition-colors hover:bg-stone-50">
                  <span>{periodLabel(p.payrollRun.period)}</span>
                  <span className="font-medium tabular-nums">₹{p.netPay.toLocaleString("en-IN")}</span>
                </button>
              </li>
            ))}
            {data.payslips.length === 0 && <li className="py-2 text-sm text-stone-500">No payslips published yet</li>}
          </ul>
        </div>

        {/* announcements */}
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <h3 className="mb-2 text-sm font-semibold">Announcements</h3>
          <ul className="divide-y divide-stone-100">
            {data.announcements.map((a) => (
              <li key={a.id} className="py-2.5">
                <div className="flex items-center justify-between gap-3"><p className="min-w-0 truncate text-sm font-medium">{a.title}</p><StatusPill status={a.priority} /></div>
                {a.body && <p className="mt-1 line-clamp-2 text-xs text-stone-500">{a.body}</p>}
              </li>
            ))}
            {data.announcements.length === 0 && <li className="py-2 text-sm text-stone-500">Nothing new</li>}
          </ul>
        </div>

        {/* holidays + goals */}
        <div className="space-y-4">
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-2 text-sm font-semibold">Upcoming holidays</h3>
            <ul className="divide-y divide-stone-100">
              {data.upcomingHolidays.map((h) => (
                <li key={h.id} className="flex items-center justify-between gap-3 py-2.5 text-sm">
                  <span className="truncate">{h.name}</span>
                  <span className="shrink-0 text-xs tabular-nums text-stone-500">{new Date(h.date).toLocaleDateString("en-IN", { day: "numeric", month: "short" })}</span>
                </li>
              ))}
              {data.upcomingHolidays.length === 0 && <li className="py-2 text-sm text-stone-500">No upcoming holidays</li>}
            </ul>
          </div>
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-2 text-sm font-semibold">My goals</h3>
            <ul className="divide-y divide-stone-100">
              {data.goals.map((g) => (
                <li key={g.id} className="py-2.5">
                  <div className="flex items-center justify-between gap-3 text-sm"><span className="min-w-0 truncate">{g.title}</span><span className="shrink-0 text-xs tabular-nums text-stone-500">{g.progress}%</span></div>
                  <div className="mt-1.5 h-1.5 rounded-full bg-stone-100"><div className="h-1.5 rounded-full bg-emerald-600" style={{ width: `${g.progress}%` }} /></div>
                </li>
              ))}
              {data.goals.length === 0 && <li className="py-2 text-sm text-stone-500">No goals assigned</li>}
            </ul>
          </div>
        </div>
      </div>
    </div>
  )
}
