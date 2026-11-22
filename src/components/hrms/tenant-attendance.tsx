"use client"
// Attendance — daily marking sheet + range reports
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, StatCard, StatusBadge, DataTable, LoadingRows, EmptyState, type Column } from "@/components/hrms/primitives"
import { CalendarCheck, Download, Loader2, CalendarRange } from "lucide-react"

interface DayRow {
  employeeId: string; name: string; code: string; department: string
  status: string; checkInAt: string | null; checkOutAt: string | null; workedMinutes: number | null; lateMinutes: number | null; overtimeMinutes: number | null; note: string | null; recordId: string | null
}

const MARK_OPTIONS = ["PRESENT", "ABSENT", "LEAVE", "HALF_DAY", "LATE"] as const

export function AttendancePage() {
  const [date, setDate] = useState(() => new Date().toISOString().slice(0, 10))
  const [range, setRange] = useState<{ from: string; to: string } | null>(null)
  const [marks, setMarks] = useState<Record<string, string>>({})
  const [saving, setSaving] = useState(false)

  const url = range ? `/api/v1/tenant/attendance?from=${range.from}&to=${range.to}` : `/api/v1/tenant/attendance?date=${date}`
  const { data, loading, error, refresh } = useApi<{
    mode: string; date?: string; isHoliday?: boolean; holidayName?: string | null
    rows?: DayRow[]
    summary?: { present: number; absent: number; leave: number; notMarked: number }
    from?: string; to?: string
    summaryRange?: Array<{ employee: { id: string; firstName: string; lastName: string; employeeCode: string }; present: number; late: number; absent: number; leave: number; halfDay: number; overtime: number; marked: number }>
  }>(url)

  const dirty = Object.keys(marks).length > 0

  const saveMarks = async () => {
    setSaving(true)
    try {
      const payload = Object.entries(marks).map(([employeeId, status]) => ({ employeeId, status }))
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

  const columnsDay: Column<DayRow>[] = [
    { key: "name", header: "Employee", sortValue: (r) => r.name, render: (r) => <div><p className="font-medium">{r.name}</p><p className="text-xs text-stone-400">{r.code} · {r.department}</p></div> },
    {
      key: "status", header: "Status", sortValue: (r) => r.status,
      render: (r) => (
        <Select value={marks[r.employeeId] || r.status} onValueChange={(v) => setMarks((m) => ({ ...m, [r.employeeId]: v }))}>
          <SelectTrigger className={`h-8 w-[130px] border-stone-200 text-xs ${marks[r.employeeId] && marks[r.employeeId] !== r.status ? "border-emerald-500 ring-1 ring-emerald-500" : ""}`}>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {MARK_OPTIONS.map((o) => <SelectItem key={o} value={o}>{o.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}</SelectItem>)}
            <SelectItem value="NOT_MARKED">Not marked</SelectItem>
          </SelectContent>
        </Select>
      ),
    },
    { key: "in", header: "In", render: (r) => r.checkInAt ? <span className="tabular-nums">{r.checkInAt}</span> : <span className="text-stone-300">—</span> },
    { key: "out", header: "Out", render: (r) => r.checkOutAt ? <span className="tabular-nums">{r.checkOutAt}</span> : <span className="text-stone-300">—</span> },
    { key: "late", header: "Late", hideOnMobile: true, render: (r) => r.lateMinutes ? <span className="text-amber-700 tabular-nums">{r.lateMinutes}m</span> : <span className="text-stone-300">—</span> },
    { key: "ot", header: "OT", hideOnMobile: true, render: (r) => r.overtimeMinutes ? <span className="text-emerald-700 tabular-nums">{r.overtimeMinutes}m</span> : <span className="text-stone-300">—</span> },
    { key: "note", header: "Note", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-400">{r.note || "—"}</span> },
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
            {!range && <Input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="h-9 w-40 border-stone-200" aria-label="Attendance date" />}
            <Button variant={range ? "default" : "outline"} size="sm" className={range ? "" : "border-stone-200"} onClick={() => setRange(range ? null : { from: new Date(Date.now() - 14 * 86400000).toISOString().slice(0, 10), to: new Date().toISOString().slice(0, 10) })}>
              <CalendarRange className="mr-1.5 h-4 w-4" />{range ? "Back to daily" : "Range report"}
            </Button>
            <Button variant="outline" size="sm" className="border-stone-200" onClick={() => window.open("/api/v1/tenant/employees/export", "_blank")}><Download className="mr-1.5 h-4 w-4" /></Button>
          </div>
        }
      />

      {!range && s && (
        <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
          <StatCard label="Present + Late" value={s.present} tone="positive" icon={<CalendarCheck className="h-5 w-5" />} />
          <StatCard label="Absent" value={s.absent} tone="danger" />
          <StatCard label="On leave" value={s.leave} tone="warning" />
          <StatCard label="Not marked" value={s.notMarked} />
        </div>
      )}

      {range ? (
        <DataTable
          columns={[
            { key: "emp", header: "Employee", sortValue: (r) => r.employee.firstName, render: (r) => <div><p className="font-medium">{r.employee.firstName} {r.employee.lastName}</p><p className="text-xs text-stone-400">{r.employee.employeeCode}</p></div> },
            { key: "present", header: "Present", sortValue: (r) => r.present, render: (r) => <span className="tabular-nums">{r.present}</span> },
            { key: "late", header: "Late", sortValue: (r) => r.late, render: (r) => <span className="tabular-nums text-amber-700">{r.late}</span> },
            { key: "absent", header: "Absent", sortValue: (r) => r.absent, render: (r) => <span className="tabular-nums text-rose-600">{r.absent}</span> },
            { key: "leave", header: "Leave", sortValue: (r) => r.leave, render: (r) => <span className="tabular-nums text-violet-700">{r.leave}</span> },
            { key: "ot", header: "Overtime", sortValue: (r) => r.overtime, hideOnMobile: true, render: (r) => <span className="tabular-nums text-stone-500">{r.overtime}m</span> },
          ]}
          rows={data?.summaryRange || []} loading={loading} error={error} onRetry={refresh} pageSize={12}
          searchKeys={(r) => `${r.employee.firstName} ${r.employee.lastName} ${r.employee.employeeCode}`}
          emptyTitle="No records in range"
        />
      ) : (
        <>
          <DataTable
            columns={columnsDay} rows={data?.rows || []} loading={loading} error={error} onRetry={refresh} pageSize={12}
            searchKeys={(r) => `${r.name} ${r.code} ${r.department}`}
            emptyTitle="No employees found"
          />
          {dirty && (
            <div className="sticky bottom-4 flex items-center justify-between rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 shadow-md">
              <p className="text-sm text-emerald-900">{Object.keys(marks).length} pending change(s)</p>
              <div className="flex gap-2">
                <Button variant="outline" size="sm" onClick={() => setMarks({})} disabled={saving}>Discard</Button>
                <Button size="sm" onClick={saveMarks} disabled={saving} className="bg-emerald-700 hover:bg-emerald-800">{saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save attendance</Button>
              </div>
            </div>
          )}
        </>
      )}
    </div>
  )
}
