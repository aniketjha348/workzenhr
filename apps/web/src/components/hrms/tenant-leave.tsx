"use client"
// Leave management — requests inbox, apply, balances, holidays view
import { useEffect, useRef, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Textarea } from "@/components/ui/textarea"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { EmployeePicker } from "@/components/hrms/employee-picker"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, StatCard, StatusBadge, DataTable, EmployeeAvatar, ConfirmDialog, type Column } from "@/components/hrms/primitives"
import { can } from "@/lib/rbac"
import { PlaneTakeoff, Plus, Loader2, CalendarDays, CheckCircle2, XCircle } from "lucide-react"

interface LeaveReqRow {
  id: string; startDate: string; endDate: string; days: number; reason: string | null; status: string; decisionNote: string | null
  employee: { id: string; firstName: string; lastName: string; employeeCode: string; department: { name: string } | null }
  leaveType: { id: string; name: string; code: string; paid: boolean }
}

const LEAVE_PAGE_SIZE = 20

export function LeavePage({ role, employeeId, initialStatus, focusId }: { role: string; employeeId: string | null; initialStatus?: string | null; focusId?: string }) {
  const canApprove = can(role, "leave:approve")
  const [page, setPage] = useState(1)
  const [searchInput, setSearchInput] = useState("")
  const [search, setSearch] = useState("")
  const [status, setStatus] = useState(() => (initialStatus && ["PENDING", "APPROVED", "REJECTED", "CANCELLED"].includes(initialStatus) ? initialStatus : "ALL"))
  const [applyOpen, setApplyOpen] = useState(false)
  const [decision, setDecision] = useState<{ row: LeaveReqRow; action: "approve" | "reject" } | null>(null)
  const [cancelTarget, setCancelTarget] = useState<LeaveReqRow | null>(null)
  const [note, setNote] = useState("")
  const [working, setWorking] = useState(false)
  const canManageLeave = can(role, "leave:manage")
  const [adjustTarget, setAdjustTarget] = useState<{ employeeId: string; leaveTypeId: string; employeeName: string; leaveTypeName: string } | null>(null)
  const [adjustForm, setAdjustForm] = useState({ adjustment: "0", reason: "" })
  const [carryOpen, setCarryOpen] = useState(false)

  useEffect(() => {
    const timer = setTimeout(() => { setSearch(searchInput.trim()); setPage(1) }, 300)
    return () => clearTimeout(timer)
  }, [searchInput])

  const params = new URLSearchParams({ page: String(page), pageSize: String(LEAVE_PAGE_SIZE) })
  if (search) params.set("q", search)
  if (status !== "ALL") params.set("status", status)
  const { data, loading, error, refresh } = useApi<{
    total: number
    requests: LeaveReqRow[]
    statusCounts: Record<string, number>
    isEmployeeScope: boolean
  }>(`/api/v1/tenant/leave-requests?${params.toString()}`)
  const { data: balances, refresh: refreshBalances } = useApi<{ year: number; balances: Array<{ id: string; entitled: number; used: number; carriedOver: number; adjustment: number; employee: { id: string; firstName: string; lastName: string }; leaveType: { id: string; name: string; code: string } }> }>("/api/v1/tenant/leave-balances")
  const { data: types } = useApi<{ leaveTypes: Array<{ id: string; code: string; name: string; annualDays: number; paid: boolean }> }>("/api/v1/tenant/leave-types")
  const { data: holidays } = useApi<{ holidays: Array<{ id: string; name: string; date: string; type: string }> }>("/api/v1/tenant/holidays?year=" + new Date().getFullYear())

  // Deep links from the dashboard carry a request id: open its decision dialog
  // once the paged list has loaded, or fall back to highlighting the row.
  const missedFocusRef = useRef<string | null>(null)
  useEffect(() => {
    if (!focusId || loading || !data?.requests) return
    const row = data.requests.find((r) => r.id === focusId)
    if (!row) {
      if (missedFocusRef.current !== focusId) {
        missedFocusRef.current = focusId
        toast.info("That leave request is not on this page — clear filters or search by employee name to locate it.")
      }
      return
    }
    if (canApprove && row.status === "PENDING" && row.employee.id !== employeeId) {
      void Promise.resolve().then(() => { setDecision({ row, action: "approve" }); setNote("") })
    } else {
      document.getElementById(`leave-request-${focusId}`)?.scrollIntoView({ block: "center" })
    }
  }, [focusId, loading, data?.requests, canApprove, employeeId])

  const apply = async (payload: { employeeId?: string; leaveTypeId: string; startDate: string; endDate: string; reason?: string; halfDay?: boolean }): Promise<boolean> => {
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/leave-requests", "POST", payload)
      toast.success(res.message)
      setApplyOpen(false)
      refresh(); refreshBalances()
      return true
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
      return false
    }
  }

  const decide = async () => {
    if (!decision) return
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>(`/api/v1/tenant/leave-requests/${decision.row.id}`, "PATCH", { action: decision.action, note: note || undefined })
      toast.success(res.message)
      setDecision(null); setNote("")
      refresh(); refreshBalances()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  const columns: Column<LeaveReqRow>[] = [
    {
      key: "employee", header: data?.isEmployeeScope ? "Leave" : "Employee", sortValue: (r) => r.employee.firstName,
      render: (r) => data?.isEmployeeScope ? (
        <div><p className="font-medium">{r.leaveType.name}</p><p className="text-xs text-stone-400">{fmtDate(r.startDate)} â†’ {fmtDate(r.endDate)}</p></div>
      ) : (
        <div className="flex items-center gap-2.5">
          <EmployeeAvatar name={`${r.employee.firstName} ${r.employee.lastName}`} id={r.employee.employeeCode} size="sm" />
          <div><p className="font-medium">{r.employee.firstName} {r.employee.lastName}</p><p className="text-xs text-stone-400">{r.employee.employeeCode}{r.employee.department ? ` · ${r.employee.department.name}` : ""}</p></div>
        </div>
      ),
    },
    { key: "type", header: "Type", render: (r) => <div><p className="text-sm">{r.leaveType.code}</p><p className="text-xs text-stone-400">{r.leaveType.paid ? "paid" : "unpaid"}</p></div> },
    { key: "days", header: "Days", sortValue: (r) => r.days, render: (r) => <span className="tabular-nums">{r.days}</span> },
    { key: "dates", header: "Dates", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{fmtDate(r.startDate)} â†’ {fmtDate(r.endDate)}</span> },
    { key: "reason", header: "Reason", hideOnMobile: true, render: (r) => <span className="line-clamp-1 max-w-[180px] text-xs text-stone-500">{r.reason || "—"}</span> },
    { key: "status", header: "Status", sortValue: (r) => r.status, render: (r) => <StatusBadge status={r.status} /> },
    {
      key: "actions", header: "", render: (r) => (
        <div className="flex justify-end gap-1.5">
          {/* Separation of duties: nobody decides their own request except the
              Owner (the server enforces the same rule). Self-service requests
              are withdrawn with Cancel instead. */}
          {r.status === "PENDING" && canApprove && (r.employee.id !== employeeId || role === "OWNER") && (
            <>
              <Button size="sm" className="h-8 bg-emerald-700 px-2 text-xs hover:bg-emerald-800" onClick={() => { setDecision({ row: r, action: "approve" }); setNote("") }}><CheckCircle2 className="mr-1 h-3.5 w-3.5" />Approve</Button>
              <Button size="sm" variant="outline" className="h-8 border-rose-200 px-2 text-xs text-rose-600" onClick={() => { setDecision({ row: r, action: "reject" }); setNote("") }}><XCircle className="mr-1 h-3.5 w-3.5" />Reject</Button>
            </>
          )}
          {/* Matches the PATCH cancel rule: your own request, or one you can approve. */}
          {(r.status === "PENDING" || r.status === "APPROVED") && (r.employee.id === employeeId || canApprove) && (
            <Button size="sm" variant="outline" className="h-8 border-stone-200 px-2 text-xs" onClick={() => setCancelTarget(r)}>Cancel</Button>
          )}
        </div>
      ),
      className: "text-right",
    },
  ]

  const myBalances = balances?.balances.filter((b) => employeeId && b.employee.id === employeeId) || (data?.isEmployeeScope ? balances?.balances || [] : [])

  return (
    <div className="space-y-5">
      <PageHeader
        title={data?.isEmployeeScope ? "My leave" : "Leave management"}
        description={data?.isEmployeeScope ? "Your leave requests and balances." : "Requests, approvals, balances and the holiday calendar."}
        breadcrumbs={["Time", "Leave"]}
        actions={
          <div className="flex items-center gap-2">
            {canManageLeave && (
              <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setCarryOpen(true)}>Carry-forward</Button>
            )}
            <Button size="sm" className="bg-primary hover:bg-primary/90" onClick={() => setApplyOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Apply for leave</Button>
          </div>
        }
      />

      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <StatCard label="Pending" value={data?.statusCounts?.PENDING ?? 0} tone="warning" icon={<PlaneTakeoff className="h-5 w-5" />} />
        <StatCard label="Approved" value={data?.statusCounts?.APPROVED ?? 0} tone="positive" />
        <StatCard label="Rejected" value={data?.statusCounts?.REJECTED ?? 0} tone="danger" />
        {employeeId
          ? <StatCard label="My balance" value={myBalances.reduce((s, b) => s + Math.max(0, b.entitled + (b.carriedOver || 0) + (b.adjustment || 0) - b.used), 0)} sub="total days remaining" />
          : <StatCard label="Leave types" value={types?.leaveTypes.length ?? "—"} sub="configured for workspace" />}
      </div>

      {myBalances.length > 0 && (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {myBalances.map((b) => {
            const extras = (b.carriedOver || 0) + (b.adjustment || 0)
            const total = b.entitled + extras
            const rem = Math.max(0, total - b.used)
            return (
              <div key={b.id} className="rounded-lg border border-stone-200 bg-white p-4">
                <div className="flex items-start justify-between">
                  <p className="text-xs text-stone-400">{b.leaveType.name}</p>
                  {canManageLeave && (
                    <button type="button" aria-label={`Adjust ${b.leaveType.name} balance`} className="text-xs font-medium text-emerald-700 hover:underline"
                      onClick={() => { setAdjustTarget({ employeeId: b.employee.id, leaveTypeId: b.leaveType.id, employeeName: `${b.employee.firstName} ${b.employee.lastName}`, leaveTypeName: b.leaveType.name }); setAdjustForm({ adjustment: "0", reason: "" }) }}>
                      Adjust
                    </button>
                  )}
                </div>
                <p className="mt-1 text-xl font-semibold tabular-nums">{rem}<span className="text-sm font-normal text-stone-400"> / {total} days</span></p>
                {extras !== 0 && (
                  <p className="text-[11px] text-stone-400">
                    {(b.carriedOver || 0) > 0 && `${b.carriedOver} carried forward`}
                    {(b.carriedOver || 0) > 0 && (b.adjustment || 0) !== 0 && " · "}
                    {(b.adjustment || 0) !== 0 && `${b.adjustment > 0 ? "+" : ""}${b.adjustment} adjusted`}
                  </p>
                )}
                <div role="progressbar" aria-label={`${b.leaveType.name} leave used`} aria-valuemin={0} aria-valuemax={total} aria-valuenow={b.used} className="mt-2 h-1.5 rounded-full bg-stone-100"><div className="h-1.5 rounded-full bg-emerald-600" style={{ width: `${total ? (b.used / total) * 100 : 0}%` }} /></div>
              </div>
            )
          })}
        </div>
      )}

      <DataTable
        columns={columns.map((col) => col.key === "employee" ? { ...col, render: (r: LeaveReqRow) => <div id={`leave-request-${r.id}`}>{col.render(r)}</div> } : col)} rows={data?.requests || []} loading={loading} error={error} onRetry={refresh}
        server={{
          total: data?.total ?? 0,
          page,
          pageSize: LEAVE_PAGE_SIZE,
          search: searchInput,
          onSearchChange: (value) => { setSearchInput(value); setPage(1) },
          filterValues: { status },
          onFilterChange: (key, value) => { if (key === "status") { setStatus(value); setPage(1) } },
          onPageChange: setPage,
        }}
        filters={[{ key: "status", label: "status", options: ["PENDING", "APPROVED", "REJECTED", "CANCELLED"].map((s) => ({ value: s, label: s.toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) })) }]}
        emptyTitle="No leave requests" emptyDescription="Requests appear here as employees apply."
      />

      <ApplyLeaveDialog
        open={applyOpen} onOpenChange={setApplyOpen}
        types={types?.leaveTypes || []}
        myBalances={myBalances.map((b) => ({ leaveTypeId: b.leaveType.id, remaining: Math.max(0, b.entitled + (b.carriedOver || 0) + (b.adjustment || 0) - b.used) }))}
        canFileForOthers={canApprove} hasSelf={Boolean(employeeId)} onApply={apply}
      />

      <Dialog open={!!decision} onOpenChange={(v) => !v && setDecision(null)}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>{decision?.action === "approve" ? "Approve leave" : "Reject leave"}</DialogTitle>
          </DialogHeader>
          {decision && (
            <div className="space-y-3 py-1 text-sm">
              <div className="rounded-md bg-stone-50 p-3 ring-1 ring-inset ring-stone-200">
                <p className="font-medium">{decision.row.employee.firstName} {decision.row.employee.lastName} · {decision.row.leaveType.name}</p>
                <p className="mt-0.5 text-xs text-stone-500">{decision.row.days} day(s) · {fmtDate(decision.row.startDate)} â†’ {fmtDate(decision.row.endDate)}</p>
                {decision.row.reason && <p className="mt-1 text-xs text-stone-500">Reason: {decision.row.reason}</p>}
                {decision.action === "approve" && (
                  <p className="mt-2 border-t border-stone-200 pt-2 text-xs text-muted-foreground">
                    Balance impact: {decision.row.days} day(s) of {decision.row.leaveType.name} will be deducted on approval.
                  </p>
                )}
              </div>
              <div className="space-y-1"><Label htmlFor="leave-decision-note">Note to employee (optional)</Label><Textarea id="leave-decision-note" rows={2} value={note} onChange={(e) => setNote(e.target.value)} className="border-stone-200" /></div>
            </div>
          )}
          <DialogFooter>
            <Button variant="outline" onClick={() => setDecision(null)} disabled={working}>Cancel</Button>
            <Button onClick={decide} disabled={working} className={decision?.action === "approve" ? "bg-primary hover:bg-primary/90" : "bg-rose-600 hover:bg-rose-700"}>
              {working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}{decision?.action === "approve" ? "Approve" : "Reject"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={!!cancelTarget}
        onOpenChange={(v) => !v && setCancelTarget(null)}
        title="Cancel leave request?"
        description={cancelTarget ? `${cancelTarget.employee.firstName} ${cancelTarget.employee.lastName} · ${cancelTarget.days} day(s) of ${cancelTarget.leaveType.name}. This cannot be undone.` : undefined}
        confirmLabel="Cancel request"
        destructive
        loading={working}
        onConfirm={async () => {
          if (!cancelTarget) return
          setWorking(true)
          try { await mutate(`/api/v1/tenant/leave-requests/${cancelTarget.id}`, "PATCH", { action: "cancel" }); toast.success("Cancelled"); setCancelTarget(null); refresh() }
          catch (e) { toast.error(e instanceof Error ? e.message : "Failed") }
          finally { setWorking(false) }
        }}
      />
      <ConfirmDialog
        open={carryOpen}
        onOpenChange={setCarryOpen}
        title="Process carry-forward?"
        description={`Unused leave from ${balances?.year ? balances.year - 1 : "the previous year"} will be carried into ${balances?.year ?? "the current year"}, capped by each leave type's carry-forward limit. This is idempotent — re-running never double-counts.`}
        confirmLabel="Process carry-forward"
        loading={working}
        onConfirm={async () => {
          setWorking(true)
          try {
            const res = await mutate<{ message?: string }>("/api/v1/tenant/leave-balances/carry-forward", "POST", {})
            toast.success(res?.message || "Carry-forward processed")
            setCarryOpen(false); refreshBalances()
          } catch (e) { toast.error(e instanceof ApiClientError ? e.message : "Failed") }
          finally { setWorking(false) }
        }}
      />

      <Dialog open={!!adjustTarget} onOpenChange={(v) => !v && setAdjustTarget(null)}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Adjust balance — {adjustTarget?.leaveTypeName}</DialogTitle>
          </DialogHeader>
          <div className="space-y-3 py-1">
            <p className="text-sm text-stone-500">{adjustTarget?.employeeName} · year {balances?.year}</p>
            <div className="space-y-1">
              <Label htmlFor="balance-adjustment">Adjustment (days; negative for encashment)</Label>
              <Input id="balance-adjustment" type="number" step="0.5" value={adjustForm.adjustment} onChange={(e) => setAdjustForm((f) => ({ ...f, adjustment: e.target.value }))} className="border-stone-200" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="balance-reason">Reason *</Label>
              <Textarea id="balance-reason" rows={2} value={adjustForm.reason} onChange={(e) => setAdjustForm((f) => ({ ...f, reason: e.target.value }))} className="border-stone-200" placeholder="e.g. encashed 3 days, or added missed accrual" />
            </div>
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setAdjustTarget(null)} disabled={working}>Cancel</Button>
            <Button
              className="bg-primary hover:bg-primary/90"
              disabled={working || !adjustTarget || adjustForm.reason.trim().length < 3 || Number.isNaN(Number(adjustForm.adjustment))}
              onClick={async () => {
                if (!adjustTarget) return
                setWorking(true)
                try {
                  const res = await mutate<{ message?: string }>("/api/v1/tenant/leave-balances/adjust", "POST", {
                    employeeId: adjustTarget.employeeId,
                    leaveTypeId: adjustTarget.leaveTypeId,
                    adjustment: Number(adjustForm.adjustment),
                    reason: adjustForm.reason.trim(),
                  })
                  toast.success(res?.message || "Adjustment recorded")
                  setAdjustTarget(null); refreshBalances()
                } catch (e) { toast.error(e instanceof ApiClientError ? e.message : "Failed") }
                finally { setWorking(false) }
              }}
            >
              {working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save adjustment
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  )
}

function countWorkingDays(fromStr: string, toStr: string): number {
  if (!fromStr || !toStr || toStr < fromStr) return 0
  const start = new Date(`${fromStr}T00:00:00`)
  const end = new Date(`${toStr}T00:00:00`)
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return 0
  let count = 0
  for (let d = new Date(start); d <= end; d.setDate(d.getDate() + 1)) {
    const dow = d.getDay()
    if (dow !== 0 && dow !== 6) count += 1
  }
  return count
}

function ApplyLeaveDialog({ open, onOpenChange, types, myBalances, canFileForOthers, hasSelf, onApply }: {
  open: boolean; onOpenChange: (v: boolean) => void
  types: Array<{ id: string; code: string; name: string; annualDays: number; paid: boolean }>
  myBalances: Array<{ leaveTypeId: string; remaining: number }>
  canFileForOthers: boolean
  hasSelf: boolean
  onApply: (payload: { employeeId?: string; leaveTypeId: string; startDate: string; endDate: string; reason?: string; halfDay?: boolean }) => Promise<boolean>
}) {
  const [form, setForm] = useState({ employeeId: "", leaveTypeId: "", startDate: "", endDate: "", reason: "", halfDay: false })
  const [submitting, setSubmitting] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const needsEmployee = !hasSelf
  const isSelfRequest = hasSelf && !form.employeeId
  const balanceByType = new Map(myBalances.map((b) => [b.leaveTypeId, b.remaining]))
  const selectedBalance = isSelfRequest && form.leaveTypeId ? balanceByType.get(form.leaveTypeId) : undefined
  const estimatedDays = form.halfDay ? (form.startDate ? 0.5 : 0) : countWorkingDays(form.startDate, form.endDate)

  const submit = async () => {
    const endDate = form.halfDay ? form.startDate : form.endDate
    if (!form.leaveTypeId || !form.startDate || !endDate) { setFormError("Select a leave type and both dates."); return }
    if (needsEmployee && !form.employeeId) { setFormError("Select the employee this request is for."); return }
    if (endDate < form.startDate) { setFormError("The end date cannot be before the start date."); return }
    setFormError(null)
    setSubmitting(true)
    // Only clear the form once the server accepts the request; any 4xx/5xx
    // must preserve every value the user entered.
    const ok = await onApply({
      employeeId: form.employeeId || undefined, leaveTypeId: form.leaveTypeId,
      startDate: form.startDate, endDate,
      reason: form.reason || undefined, halfDay: form.halfDay || undefined,
    })
    setSubmitting(false)
    if (ok) setForm({ employeeId: "", leaveTypeId: "", startDate: "", endDate: "", reason: "", halfDay: false })
  }

  return (
    <Dialog open={open} onOpenChange={(v) => { if (!v) setFormError(null); onOpenChange(v) }}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Apply for leave</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          {canFileForOthers && (
            <div className="space-y-1">
              <Label htmlFor="leave-employee">Employee {hasSelf ? <span className="text-stone-400">(you, unless selected)</span> : <span className="text-rose-600">*</span>}</Label>
              <EmployeePicker id="leave-employee" value={form.employeeId} onChange={(id) => setForm((f) => ({ ...f, employeeId: id }))} placeholder={hasSelf ? "Myself (default)" : "Search employee…"} />
            </div>
          )}
          <div className="space-y-1">
            <div className="flex items-center justify-between">
              <Label htmlFor="leave-type">Leave type</Label>
              {selectedBalance !== undefined && (
                <span className="text-xs font-medium text-primary tabular-nums">{selectedBalance} day{selectedBalance === 1 ? "" : "s"} left</span>
              )}
            </div>
            <Select value={form.leaveTypeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, leaveTypeId: v }))}>
              <SelectTrigger id="leave-type" className="border-border"><SelectValue placeholder="Select type" /></SelectTrigger>
              <SelectContent>
                {types.map((t) => {
                  const rem = isSelfRequest ? balanceByType.get(t.id) : undefined
                  return (
                    <SelectItem key={t.id} value={t.id}>
                      {t.name} ({rem !== undefined ? `${rem} left · ` : ""}{t.annualDays}d/yr{t.paid ? "" : ", unpaid"})
                    </SelectItem>
                  )
                })}
              </SelectContent>
            </Select>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="leave-from">From *</Label><Input id="leave-from" type="date" value={form.startDate} onChange={(e) => setForm((f) => ({ ...f, startDate: e.target.value, ...(f.halfDay ? { endDate: e.target.value } : {}) }))} className="border-border" /></div>
            <div className="space-y-1"><Label htmlFor="leave-to">To *</Label><Input id="leave-to" type="date" value={form.halfDay ? form.startDate : form.endDate} disabled={form.halfDay} onChange={(e) => setForm((f) => ({ ...f, endDate: e.target.value }))} className="border-border" /></div>
          </div>
          {estimatedDays > 0 && (
            <p className="rounded-md bg-muted/60 px-3 py-1.5 text-xs text-foreground tabular-nums">
              Requesting <strong>{estimatedDays}</strong> working day{estimatedDays === 1 ? "" : "s"}
              {selectedBalance !== undefined && estimatedDays > selectedBalance && (
                <span className="ml-1.5 font-medium text-rose-600">· exceeds remaining balance ({selectedBalance}d)</span>
              )}
            </p>
          )}
          <label className="flex items-center gap-2 text-sm text-stone-600">
            <input type="checkbox" checked={form.halfDay} onChange={(e) => setForm((f) => ({ ...f, halfDay: e.target.checked, endDate: e.target.checked ? f.startDate : f.endDate }))} className="h-4 w-4 accent-emerald-700" />
            Half-day (0.5 days)
          </label>
          <div className="space-y-1"><Label htmlFor="leave-reason">Reason</Label><Textarea id="leave-reason" rows={2} value={form.reason} onChange={(e) => setForm((f) => ({ ...f, reason: e.target.value }))} className="border-stone-200" placeholder="Optional" /></div>
          <p className="text-xs text-stone-400"><CalendarDays className="mr-1 inline h-3.5 w-3.5" />Weekends are excluded from the day count automatically. Paid leave is checked against your balance.</p>
        </div>
        {formError && <p role="alert" className="text-xs font-medium text-rose-600">{formError}</p>}
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={submitting}>Cancel</Button>
          <Button onClick={submit} disabled={submitting || !form.leaveTypeId || !form.startDate || !form.endDate || (needsEmployee && !form.employeeId)} className="bg-primary hover:bg-primary/90">{submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Submit request</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
