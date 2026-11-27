"use client"
// Attendance — daily marking sheet + range reports
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, downloadViaApi, ApiClientError } from "@/lib/client/api"
import { useSessionStore } from "@/components/hrms/app-root"
import { can } from "@/lib/rbac"
import { fmtDate, localDateInput } from "@/lib/client/format"
import { PageHeader, StatCard, StatusBadge, DataTable, ConfirmDialog, type Column } from "@/components/hrms/primitives"
import { CalendarCheck, Download, Loader2, CalendarRange, CheckCircle2, UserCheck } from "lucide-react"

interface DayRow {
  id?: string
  employeeId: string; name: string; code: string; department: string
  status: string; checkInAt: string | null; checkOutAt: string | null; workedMinutes: number | null; lateMinutes: number | null; overtimeMinutes: number | null; note: string | null; recordId: string | null
}

interface RangeRow {
  id?: string
  employee: { id: string; firstName: string; lastName: string; employeeCode: string }
  present: number; late: number; absent: number; leave: number; halfDay: number; overtime: number; marked: number
}

const MARK_OPTIONS = ["PRESENT", "ABSENT", "LEAVE", "HALF_DAY", "LATE"] as const

export function AttendancePage() {
  const role = useSessionStore((state) => state.session?.user?.role) || "EMPLOYEE"
  // Attendance marking is server-gated by attendance:write. Read-only roles
  // (PAYROLL_ADMIN, EMPLOYEE) must not be offered editable selects that 403.
  const canMark = can(role, "attendance:write")
  const [date, setDate] = useState(() => localDateInput())
  const [range, setRange] = useState<{ from: string; to: string } | null>(null)
  // Marks are keyed by date + employee so unsaved edits can never be applied
  // to a different day after the date input changes.
  const [marks, setMarks] = useState<Record<string, string>>({})
  const [saving, setSaving] = useState(false)
  const [dept, setDept] = useState("")
  const [q, setQ] = useState("")
  const [pendingDiscard, setPendingDiscard] = useState<{ title: string; description: string; run: () => void } | null>(null)

  const { data: deptData } = useApi<{ departments: Array<{ id: string; name: string }> }>("/api/v1/tenant/departments")

  const filters = `${dept ? `&departmentId=${dept}` : ""}${q.trim() ? `&q=${encodeURIComponent(q.trim())}` : ""}`
  const url = range ? `/api/v1/tenant/attendance?from=${range.from}&to=${range.to}${filters}` : `/api/v1/tenant/attendance?date=${date}${filters}`
  const { data, loading, error, refresh } = useApi<{
    mode: string; date?: string; isHoliday?: boolean; holidayName?: string | null
    rows?: DayRow[]
    summary?: { present: number; late: number; halfDay: number; absent: number; leave: number; notMarked: number }
    from?: string; to?: string
    summaryRange?: RangeRow[]
  }>(url)

  const exportUrl = range
    ? `/api/v1/tenant/attendance/export?from=${range.from}&to=${range.to}`
    : `/api/v1/tenant/attendance/export?date=${date}`

  const markKey = (employeeId: string) => `${date}:${employeeId}`
  const dirty = Object.keys(marks).length > 0
  const changeDate = (next: string) => {
    const apply = () => { setMarks({}); setDate(next) }
    if (dirty) {
      setPendingDiscard({
        title: "Discard unsaved attendance changes?",
        description: "Changing the date will discard your pending marks.",
        run: apply,
      })
      return
    }
    apply()
  }
  const toggleRange = () => {
    const apply = () => {
      setMarks({})
      setRange(range ? null : { from: localDateInput(new Date(Date.now() - 14 * 86_400_000)), to: localDateInput() })
    }
    if (dirty) {
      setPendingDiscard({
        title: "Discard unsaved attendance changes?",
        description: "Switching views will discard your pending marks.",
        run: apply,
      })
      return
    }
    apply()
  }
  const unmarkedRows = (data?.rows || []).filter((r) => (marks[markKey(r.employeeId)] || r.status) === "NOT_MARKED")
  const markUnmarkedPresent = () => {
    if (unmarkedRows.length === 0) return
    setMarks((prev) => {
      const next = { ...prev }
      for (const r of unmarkedRows) next[markKey(r.employeeId)] = "PRESENT"
      return next
    })
  }
  const exportCsv = async () => {
    try {
      await downloadViaApi(exportUrl, range ? `attendance-${range.from}-to-${range.to}.csv` : `attendance-${date}.csv`)
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Export failed")
    }
  }

  const saveMarks = async () => {
    setSaving(true)
    try {
      const payload = Object.entries(marks).map(([key, status]) => ({ employeeId: key.slice(date.length + 1), status }))
      const res = await mutate<{ message: string; updated: number }>("/api/v1/tenant/attendance", "POST", { date, marks: payload })
      toast.success(res.message || `Marked ${res.updated} employees`)
      setMarks({})
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setSaving(false)
    }
  }

  const columnsDay: Column<DayRow>[] = [    { key: "name", header: "Employee", sortValue: (r) => r.name, render: (r) => <div><p className="font-medium">{r.name}</p><p className="text-xs text-stone-400">{r.code} · {r.department}</p></div> },
    {
      key: "status", header: "Status", sortValue: (r) => r.status,
      render: (r) => canMark ? (
        <Select value={marks[markKey(r.employeeId)] || r.status} onValueChange={(v) => setMarks((m) => ({ ...m, [markKey(r.employeeId)]: v }))}>
          <SelectTrigger className={`h-8 w-[130px] border-stone-200 text-xs ${marks[markKey(r.employeeId)] && marks[markKey(r.employeeId)] !== r.status ? "border-emerald-500 ring-1 ring-emerald-500" : ""}`}>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {MARK_OPTIONS.map((o) => <SelectItem key={o} value={o}>{o.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}</SelectItem>)}
            <SelectItem value="NOT_MARKED">Not marked</SelectItem>
          </SelectContent>
        </Select>
      ) : (
        <StatusBadge status={r.status} />
      ),
    },
    { key: "in", header: "In", render: (r) => r.checkInAt ? <span className="tabular-nums">{r.checkInAt}</span> : <span className="text-stone-300">—</span> },
    { key: "out", header: "Out", render: (r) => r.checkOutAt ? <span className="tabular-nums">{r.checkOutAt}</span> : <span className="text-stone-300">—</span> },
    { key: "late", header: "Late", hideOnMobile: true, render: (r) => r.lateMinutes ? <span className="text-amber-700 tabular-nums">{r.lateMinutes}m</span> : <span className="text-stone-300">—</span> },
    { key: "ot", header: "OT", hideOnMobile: true, render: (r) => r.overtimeMinutes ? <span className="text-emerald-700 tabular-nums">{r.overtimeMinutes}m</span> : <span className="text-stone-300">—</span> },
    { key: "note", header: "Note", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-400">{r.note || "—"}</span> },
  ]

  const columnsRange: Column<RangeRow>[] = [
    { key: "emp", header: "Employee", sortValue: (r) => r.employee.firstName, render: (r) => <div><p className="font-medium">{r.employee.firstName} {r.employee.lastName}</p><p className="text-xs text-stone-400">{r.employee.employeeCode}</p></div> },
    { key: "present", header: "Present", sortValue: (r) => r.present, render: (r) => <span className="tabular-nums">{r.present}</span> },
    { key: "late", header: "Late", sortValue: (r) => r.late, render: (r) => <span className="tabular-nums text-amber-700">{r.late}</span> },
    { key: "absent", header: "Absent", sortValue: (r) => r.absent, render: (r) => <span className="tabular-nums text-rose-600">{r.absent}</span> },
    { key: "leave", header: "Leave", sortValue: (r) => r.leave, render: (r) => <span className="tabular-nums text-stone-600">{r.leave}</span> },
    { key: "half", header: "Half-day", sortValue: (r) => r.halfDay, hideOnMobile: true, render: (r) => <span className="tabular-nums text-stone-500">{r.halfDay}</span> },
    { key: "ot", header: "Overtime", sortValue: (r) => r.overtime, hideOnMobile: true, render: (r) => <span className="tabular-nums text-stone-500">{r.overtime}m</span> },
  ]

  const s = data?.summary
  return (
    <div className="space-y-5">
      <PageHeader
        title="Attendance"
        description={range ? `Report from ${fmtDate(range.from)} to ${fmtDate(range.to)}` : `Daily attendance sheet — ${fmtDate(date)}${data?.isHoliday ? ` · Holiday: ${data.holidayName}` : ""}`}
        breadcrumbs={["Time", "Attendance"]}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            {!range && <Input type="date" value={date} onChange={(e) => changeDate(e.target.value)} className="h-9 w-40 border-stone-200" aria-label="Attendance date" />}
            <Button variant={range ? "default" : "outline"} size="sm" className={range ? "" : "border-stone-200"} onClick={toggleRange}>
              <CalendarRange className="mr-1.5 h-4 w-4" />{range ? "Back to daily" : "Range report"}
            </Button>
            <Button variant="outline" size="sm" className="border-stone-200" onClick={exportCsv} aria-label="Export attendance CSV"><Download className="mr-1.5 h-4 w-4" />CSV</Button>
          </div>
        }
      />

      {/* Filters */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <Select value={dept || "ALL"} onValueChange={(v) => setDept(v === "ALL" ? "" : v)}>
            <SelectTrigger className="h-9 w-full border-border bg-card text-xs sm:w-48" aria-label="Filter by department"><SelectValue placeholder="All departments" /></SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All departments</SelectItem>
              {(deptData?.departments || []).map((d) => <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>)}
            </SelectContent>
          </Select>
          <Input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search name or code…" className="h-9 w-full border-border bg-card text-xs sm:w-52" aria-label="Search employees" />
          {(dept || q) && <Button variant="ghost" size="sm" className="h-9 text-xs text-muted-foreground" onClick={() => { setDept(""); setQ("") }}>Clear filters</Button>}
        </div>
        {!range && canMark && unmarkedRows.length > 0 && (
          <Button variant="outline" size="sm" className="h-9 text-xs" onClick={markUnmarkedPresent}>
            <UserCheck className="mr-1.5 h-3.5 w-3.5" aria-hidden />Mark {unmarkedRows.length} unmarked present
          </Button>
        )}
      </div>

      {!range && s && canMark && <CorrectionsInbox />}

      {!range && s && (
        <div className="grid grid-cols-2 gap-4 sm:grid-cols-3 xl:grid-cols-6">
          <StatCard label="Present + Late" value={s.present} tone="positive" icon={<CalendarCheck className="h-5 w-5" />} />
          <StatCard label="Late" value={s.late} tone="warning" />
          <StatCard label="Half-day" value={s.halfDay} />
          <StatCard label="Absent" value={s.absent} tone="danger" />
          <StatCard label="On leave" value={s.leave} tone="warning" />
          <StatCard label="Not marked" value={s.notMarked} />
        </div>
      )}

      {range ? (
        <DataTable<RangeRow>
          columns={columnsRange}
          rows={data?.summaryRange || []} loading={loading} error={error} onRetry={refresh} pageSize={12}
          emptyTitle="No records in range"
        />
      ) : (
        <>
          <DataTable<DayRow>
            columns={columnsDay} rows={data?.rows || []} loading={loading} error={error} onRetry={refresh} pageSize={12}
            emptyTitle="No employees found"
          />
          {dirty && canMark && (
            <div className="sticky bottom-4 flex flex-col gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 shadow-md sm:flex-row sm:items-center sm:justify-between">
              <p className="text-sm text-emerald-900">{Object.keys(marks).length} pending change(s)</p>
              <div className="flex gap-2">
                <Button variant="outline" size="sm" className="flex-1 sm:flex-none" onClick={() => setMarks({})} disabled={saving}>Discard</Button>
                <Button size="sm" onClick={saveMarks} disabled={saving} className="flex-1 sm:flex-none">{saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save attendance</Button>
              </div>
            </div>
          )}
        </>
      )}

      <ConfirmDialog
        open={!!pendingDiscard}
        onOpenChange={(v) => { if (!v) setPendingDiscard(null) }}
        title={pendingDiscard?.title || ""}
        description={pendingDiscard?.description}
        confirmLabel="Discard changes"
        destructive
        onConfirm={() => {
          const run = pendingDiscard?.run
          setPendingDiscard(null)
          run?.()
        }}
      />
    </div>
  )
}

// Pending attendance correction requests for the current approver's scope.
// Approving applies the requested values to the attendance record server-side.
function CorrectionsInbox() {
  const { data, loading, error, refresh } = useApi<{
    total: number; pendingCount: number
    corrections: Array<{
      id: string; date: string; requestedStatus: string; requestedCheckIn: string | null; requestedCheckOut: string | null
      reason: string; status: string; requestedBy: string
      employee: { firstName: string; lastName: string; employeeCode: string; department: { name: string } | null }
    }>
  }>("/api/v1/tenant/attendance/corrections?status=PENDING&pageSize=10")
  const [busy, setBusy] = useState(false)

  if (loading) return null
  if (error || !data || data.pendingCount === 0) return null

  const decide = async (id: string, action: "approve" | "reject") => {
    setBusy(true)
    try {
      const res = await mutate<{ message?: string }>(`/api/v1/tenant/attendance/corrections/${id}`, "PATCH", { action })
      toast.success(res?.message || (action === "approve" ? "Correction approved" : "Correction rejected"))
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setBusy(false)
    }
  }

  return (
    <section aria-labelledby="corrections-heading" className="rounded-lg border border-amber-200 bg-amber-50/60 p-4">
      <h2 id="corrections-heading" className="text-sm font-semibold text-stone-900">Correction requests <span className="ml-1 rounded-full bg-amber-200 px-2 py-0.5 text-xs tabular-nums">{data.pendingCount}</span></h2>
      <ul className="mt-3 space-y-2">
        {data.corrections.map((c) => (
          <li key={c.id} className="flex flex-col gap-2 rounded-md border border-stone-200 bg-white p-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="text-sm">
              <p className="font-medium text-stone-900">{c.employee.firstName} {c.employee.lastName} <span className="font-normal text-stone-400">· {c.employee.employeeCode}{c.employee.department ? ` · ${c.employee.department.name}` : ""}</span></p>
              <p className="mt-0.5 text-xs text-stone-600">
                {fmtDate(c.date)} â†’ {c.requestedStatus.charAt(0) + c.requestedStatus.slice(1).toLowerCase().replace("_", " ")}
                {c.requestedCheckIn ? ` · In ${c.requestedCheckIn}` : ""}{c.requestedCheckOut ? ` · Out ${c.requestedCheckOut}` : ""}
              </p>
              <p className="mt-0.5 text-xs text-stone-500">“{c.reason}” — requested by {c.requestedBy}</p>
            </div>
            <div className="flex shrink-0 gap-2">
              <Button size="sm" className="bg-primary hover:bg-primary/90" disabled={busy} onClick={() => decide(c.id, "approve")}><CheckCircle2 className="mr-1 h-4 w-4" />Approve</Button>
              <Button size="sm" variant="outline" className="border-rose-200 text-rose-600 hover:bg-rose-50" disabled={busy} onClick={() => decide(c.id, "reject")}>Reject</Button>
            </div>
          </li>
        ))}
      </ul>
    </section>
  )
}
