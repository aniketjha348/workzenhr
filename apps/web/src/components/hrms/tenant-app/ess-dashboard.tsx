"use client"
import { useRef, useState } from "react"
import { toast } from "sonner"
import { useApi, mutate } from "@/lib/client/api"
import { Button } from "@/components/ui/button"
import { PageHeader, StatCard, StatusBadge, ErrorState } from "@/components/hrms/primitives"
import { fmtDate, periodLabel, money } from "@/lib/client/format"
import { AttendanceCalendar } from "./attendance-calendar"
import { CorrectionDialog } from "./correction-dialog"
import { Clock, MapPin, ArrowRight, CalendarDays, Bell, Target, Camera, Check, X } from "lucide-react"

interface EssData {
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
}

export function EssDashboard({ go }: { go: (r: string) => void }) {
  const { data, loading, error, refresh } = useApi<EssData>("/api/v1/tenant/ess")
  const [busy, setBusy] = useState(false)
  const [correctionOpen, setCorrectionOpen] = useState(false)
  const [selfieName, setSelfieName] = useState<string | null>(null)
  const selfieInput = useRef<HTMLInputElement>(null)

  const punch = async (action: "check-in" | "check-out") => {
    setBusy(true)
    try {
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
      // Attach the selected selfie (if any) as a data URL.
      const file = selfieInput.current?.files?.[0] || null
      let selfieImage: string | undefined
      if (file) {
        selfieImage = await new Promise<string>((resolve, reject) => {
          const reader = new FileReader()
          reader.onload = () => resolve(String(reader.result))
          reader.onerror = () => reject(new Error("Could not read the selfie image"))
          reader.readAsDataURL(file)
        })
      }
      const res = await mutate<{ message: string }>("/api/v1/tenant/attendance/check-in", "POST", { action, method: loc ? "MOBILE_GPS" : "WEB", ...(loc || {}), ...(selfieImage ? { selfieImage } : {}) })
      toast.success(res.message)
      if (selfieInput.current) selfieInput.current.value = ""
      setSelfieName(null)
      refresh()
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Failed")
    } finally { setBusy(false) }
  }

  if (loading) return (
    <div className="mx-auto max-w-5xl animate-pulse space-y-5">
      <div className="h-16 rounded-lg bg-stone-100" />
      <div className="h-40 rounded-lg bg-stone-100" />
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">{[1, 2, 3, 4].map((i) => <div key={i} className="h-24 rounded-lg bg-stone-100" />)}</div>
    </div>
  )
  if (error || !data) return <ErrorState message={error || "Could not load your workspace"} onRetry={refresh} />

  const e = data.employee
  const t = data.todayAttendance
  const clockedIn = t?.checkInAt && !t?.checkOutAt
  const hour = new Date().getHours()

  return (
    <div className="mx-auto max-w-5xl space-y-6">
      <PageHeader
        title={`Good ${hour < 12 ? "morning" : hour < 17 ? "afternoon" : "evening"}, ${e.firstName}`}
        description={`${e.designation?.title || "—"} · ${e.department?.name || "—"}${e.manager ? ` · reporting to ${e.manager.firstName} ${e.manager.lastName}` : ""}`}
      />

      {/* My Day — punch hero */}
      <section aria-labelledby="my-day-heading" className="overflow-hidden rounded-lg border border-stone-200 bg-white">
        <div className="flex flex-col gap-5 p-5 sm:flex-row sm:items-center sm:justify-between sm:p-6">
          <div>
            <h2 id="my-day-heading" className="flex items-center gap-2 text-sm font-semibold text-stone-900"><Clock className="h-4 w-4 text-emerald-700" aria-hidden />My day</h2>
            <p className="mt-2 text-sm tabular-nums text-stone-600">
              {t?.checkInAt ? `In ${t.checkInAt}` : "Not checked in"}{t?.checkOutAt ? ` · Out ${t.checkOutAt}` : clockedIn ? " · On the clock" : ""}
            </p>
            <p className="mt-1 inline-flex items-center gap-1.5 text-xs text-stone-500"><MapPin className="h-3.5 w-3.5" aria-hidden />{e.workLocation || "Location captured on punch"}</p>
          </div>
          <div className="flex shrink-0 flex-wrap items-center gap-2">
            {selfieName ? (
              <span className="inline-flex h-9 items-center gap-1.5 rounded-md border border-emerald-200 bg-emerald-50 px-2.5 text-xs font-medium text-emerald-800">
                <Check className="h-3.5 w-3.5" aria-hidden />
                Selfie attached
                <button
                  type="button"
                  onClick={() => { if (selfieInput.current) selfieInput.current.value = ""; setSelfieName(null) }}
                  aria-label="Remove attached selfie"
                  className="ml-0.5 rounded p-0.5 hover:bg-emerald-100"
                >
                  <X className="h-3 w-3" aria-hidden />
                </button>
              </span>
            ) : (
              <label className="inline-flex h-9 cursor-pointer items-center gap-1.5 rounded-md border border-border px-3 text-sm text-muted-foreground hover:bg-muted/60 hover:text-foreground" title="Attach a punch selfie (optional unless your workspace requires it)">
                <Camera className="h-3.5 w-3.5" aria-hidden />
                Camera
                <input
                  ref={selfieInput}
                  type="file"
                  accept="image/*"
                  capture="user"
                  className="hidden"
                  aria-label="Attach punch selfie"
                  onChange={(ev) => setSelfieName(ev.target.files?.[0]?.name || null)}
                />
              </label>
            )}
            {!t?.checkInAt && <Button onClick={() => punch("check-in")} disabled={busy} aria-busy={busy}>{busy ? "Checking in…" : "Check in"}</Button>}
            {clockedIn && <Button variant="outline" onClick={() => punch("check-out")} disabled={busy} aria-busy={busy}>{busy ? "Checking out…" : "Check out"}</Button>}
            {t?.checkOutAt && <span className="inline-flex h-9 items-center rounded-md border border-border px-3 text-sm text-muted-foreground">Day complete</span>}
            <Button variant="outline" size="sm" onClick={() => setCorrectionOpen(true)}>Request correction</Button>
          </div>
        </div>
      </section>

      <CorrectionDialog
        open={correctionOpen}
        onOpenChange={setCorrectionOpen}
        onDone={refresh}
      />

      {/* This month */}
      <section aria-labelledby="month-heading">
        <h2 id="month-heading" className="mb-3 text-xs font-semibold uppercase tracking-wider text-muted-foreground">This month</h2>
        <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
          <StatCard label="Present" value={data.attendanceThisMonth.present} sub="days" icon={<CalendarDays className="h-4 w-4" />} tone="positive" />
          <StatCard label="Late" value={data.attendanceThisMonth.late} sub="marks" icon={<Clock className="h-4 w-4" />} tone={data.attendanceThisMonth.late > 0 ? "warning" : "default"} />
          <StatCard label="On leave" value={data.attendanceThisMonth.leave} sub="days" icon={<CalendarDays className="h-4 w-4" />} />
          <StatCard label="Absent" value={data.attendanceThisMonth.absent} sub="days" icon={<CalendarDays className="h-4 w-4" />} tone={data.attendanceThisMonth.absent > 0 ? "warning" : "default"} />
        </div>
      </section>

      <AttendanceCalendar days={data.attendanceDays || []} />

      <div className="grid gap-4 lg:grid-cols-2">
        <EssPanel title="Leave balances" action={{ label: "Apply for leave", onClick: () => go("leave") }}>
          <div className="space-y-2.5">
            {data.balances.map((b) => {
              const remaining = Math.max(0, b.entitled - b.used)
              const pct = b.entitled > 0 ? Math.min(100, (remaining / b.entitled) * 100) : 0
              return (
                <div key={b.id}>
                  <div className="flex items-center justify-between gap-3 text-sm"><span className="truncate">{b.leaveType.name}</span><span className="shrink-0 text-xs tabular-nums text-stone-500">{remaining} of {b.entitled} left</span></div>
                  <div className="mt-1.5 h-1.5 rounded-full bg-stone-100" role="progressbar" aria-label={`${b.leaveType.name} remaining`} aria-valuemin={0} aria-valuemax={b.entitled} aria-valuenow={remaining}>
                    <div className="h-1.5 rounded-full bg-emerald-600" style={{ width: `${pct}%` }} />
                  </div>
                </div>
              )
            })}
            {data.balances.length === 0 && <p className="text-sm text-stone-500">No balances configured yet.</p>}
          </div>
        </EssPanel>

        <EssPanel title="My requests & payslips">
          <h3 className="text-xs font-medium uppercase tracking-wide text-stone-500">Recent leave</h3>
          <ul className="mt-1 divide-y divide-stone-100">
            {data.leaveRequests.slice(0, 2).map((r) => (
              <li key={r.id}>
                <button onClick={() => go(`leave/${r.id}`)} className="flex w-full items-center justify-between gap-3 py-2 text-left text-sm transition-colors hover:bg-stone-50">
                  <span className="truncate">{r.leaveType.name} · {r.days}d</span><StatusBadge status={r.status} />
                </button>
              </li>
            ))}
            {data.leaveRequests.length === 0 && <li className="py-2 text-sm text-stone-500">No requests yet</li>}
          </ul>
          <h3 className="mt-4 text-xs font-medium uppercase tracking-wide text-stone-500">Published payslips</h3>
          <ul className="mt-1 divide-y divide-stone-100">
            {data.payslips.slice(0, 2).map((p) => (
              <li key={p.id}>
                <button onClick={() => go(`payroll/payslip/${p.payrollRunId}/${p.id}`)} className="flex w-full items-center justify-between gap-3 py-2 text-left text-sm transition-colors hover:bg-stone-50">
                  <span>{periodLabel(p.payrollRun.period)}</span><span className="font-medium tabular-nums">{money(p.netPay)}</span>
                </button>
              </li>
            ))}
            {data.payslips.length === 0 && <li className="py-2 text-sm text-stone-500">No payslips published yet</li>}
          </ul>
        </EssPanel>

        <EssPanel title="Announcements" icon={Bell}>
          <ul className="divide-y divide-stone-100">
            {data.announcements.slice(0, 3).map((a) => (
              <li key={a.id} className="py-2">
                <div className="flex items-center justify-between gap-3"><p className="truncate text-sm font-medium">{a.title}</p><StatusBadge status={a.priority} /></div>
                {a.body && <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{a.body}</p>}
              </li>
            ))}
            {data.announcements.length === 0 && <li className="py-2 text-sm text-stone-500">Nothing new</li>}
          </ul>
        </EssPanel>

        <EssPanel title="Holidays & goals">
          <h3 className="text-xs font-medium uppercase tracking-wide text-stone-500">Upcoming holidays</h3>
          <ul className="mt-1 divide-y divide-stone-100">
            {data.upcomingHolidays.slice(0, 3).map((h) => (
              <li key={h.id} className="flex items-center justify-between gap-3 py-2 text-sm"><span className="truncate">{h.name}</span><span className="shrink-0 text-xs tabular-nums text-stone-500">{fmtDate(h.date)}</span></li>
            ))}
            {data.upcomingHolidays.length === 0 && <li className="py-2 text-sm text-stone-500">No upcoming holidays</li>}
          </ul>
          <h3 className="mt-4 flex items-center gap-1.5 text-xs font-medium uppercase tracking-wide text-stone-500"><Target className="h-3.5 w-3.5" aria-hidden />My goals</h3>
          <ul className="mt-1 divide-y divide-stone-100">
            {data.goals.slice(0, 3).map((g) => (
              <li key={g.id} className="flex items-center justify-between gap-3 py-2 text-sm"><span className="truncate">{g.title}</span><span className="shrink-0 text-xs tabular-nums text-stone-500">{g.progress}%</span></li>
            ))}
            {data.goals.length === 0 && <li className="py-2 text-sm text-stone-500">No goals assigned</li>}
          </ul>
        </EssPanel>
      </div>
    </div>
  )
}

function EssPanel({ title, action, icon: Icon, children }: { title: string; action?: { label: string; onClick: () => void }; icon?: typeof Bell; children: React.ReactNode }) {
  return (
    <div className="rounded-lg border border-stone-200 bg-white p-5">
      <div className="mb-3 flex items-center justify-between">
        <h2 className="flex items-center gap-2 text-sm font-semibold text-stone-900">{Icon && <Icon className="h-4 w-4 text-stone-500" aria-hidden />}{title}</h2>
        {action && <button onClick={action.onClick} className="inline-flex items-center gap-1 text-xs font-medium text-emerald-700 hover:underline">{action.label}<ArrowRight className="h-3.5 w-3.5" aria-hidden /></button>}
      </div>
      {children}
    </div>
  )
}
