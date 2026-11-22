"use client"
// Organization structure — departments, designations, org chart, shifts, holidays + team & settings
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { Switch } from "@/components/ui/switch"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate, fmtDateTime } from "@/lib/client/format"
import { PageHeader, DataTable, StatusBadge, ConfirmDialog, EmployeeAvatar, LoadingRows, EmptyState, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Plus, Trash2, Network, Building2, Clock, CalendarDays, UsersRound, Loader2, KeyRound, Mail } from "lucide-react"
import { ROLE_LABELS } from "@/lib/rbac"

// ---------------- Org structure ----------------
interface DeptRow { id: string; name: string; description: string | null; employeeCount: number; head: { firstName: string; lastName: string } | null }
interface DesigRow { id: string; title: string; level: number; employeeCount: number; department: { name: string } | null }
interface ShiftRow { id: string; name: string; startTime: string; endTime: string; breakMinutes: number; graceMinutes: number }
interface HolidayRow { id: string; name: string; date: string; type: string }

export function OrgStructurePage() {
  const { data: deptData, refresh: refreshDepts } = useApi<{ departments: DeptRow[] }>("/api/v1/tenant/departments")
  const { data: desigData, refresh: refreshDesigs } = useApi<{ designations: DesigRow[] }>("/api/v1/tenant/designations")
  const { data: shiftData, refresh: refreshShifts } = useApi<{ shifts: ShiftRow[] }>("/api/v1/tenant/shifts")
  const { data: holidayData, refresh: refreshHolidays } = useApi<{ holidays: HolidayRow[] }>("/api/v1/tenant/holidays")
  const { data: chartData, loading: chartLoading } = useApi<{ roots: Array<{ id: string; name: string; code: string; title: string; department: string | null; managerId: string | null }>; nodes: Array<{ id: string; name: string; code: string; title: string; department: string | null; managerId: string | null }>; total: number }>("/api/v1/tenant/org-chart")
  const { data: empList } = useApi<{ employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }> }>("/api/v1/tenant/employees?pageSize=200")

  const [dialog, setDialog] = useState<{ kind: "dept" | "desig" | "shift" | "holiday" } | null>(null)
  const [deleteTarget, setDeleteTarget] = useState<{ kind: string; id: string; name: string } | null>(null)
  const [working, setWorking] = useState(false)

  const doDelete = async () => {
    if (!deleteTarget) return
    setWorking(true)
    try {
      const paths: Record<string, string> = { dept: "departments", desig: "designations", shift: "shifts", holiday: "holidays" }
      await mutate(`/api/v1/tenant/${paths[deleteTarget.kind]}/${deleteTarget.id}`, "DELETE")
      toast.success(`${deleteTarget.name} removed`)
      setDeleteTarget(null)
      refreshDepts(); refreshDesigs(); refreshShifts(); refreshHolidays()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <div className="space-y-5">
      <PageHeader title="Organization structure" description="Departments, designations, shifts, holidays and the reporting hierarchy." breadcrumbs={["People", "Organization"]} actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setDialog({ kind: "dept" })}><Plus className="mr-1.5 h-4 w-4" />Add department</Button>} />

      <Tabs defaultValue="departments">
        <TabsList className="h-auto flex-wrap">
          <TabsTrigger value="departments">Departments</TabsTrigger>
          <TabsTrigger value="designations">Designations</TabsTrigger>
          <TabsTrigger value="chart">Org chart</TabsTrigger>
          <TabsTrigger value="shifts">Shifts</TabsTrigger>
          <TabsTrigger value="holidays">Holidays</TabsTrigger>
        </TabsList>

        <TabsContent value="departments" className="mt-4">
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {deptData?.departments.map((d) => (
              <div key={d.id} className="group rounded-lg border border-stone-200 bg-white p-4">
                <div className="flex items-start justify-between">
                  <div className="min-w-0">
                    <p className="truncate font-medium">{d.name}</p>
                    <p className="mt-0.5 line-clamp-1 text-xs text-stone-400">{d.description || "No description"}</p>
                  </div>
                  <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-300 group-hover:text-rose-500" onClick={() => setDeleteTarget({ kind: "dept", id: d.id, name: d.name })} aria-label={`Delete ${d.name}`}><Trash2 className="h-3.5 w-3.5" /></Button>
                </div>
                <div className="mt-3 flex items-center justify-between border-t border-stone-100 pt-3">
                  <span className="text-xs text-stone-500">{d.employeeCount} employees</span>
                  {d.head && <span className="flex items-center gap-1.5 text-xs text-stone-500"><EmployeeAvatar name={`${d.head.firstName} ${d.head.lastName}`} size="sm" />{d.head.firstName}</span>}
                </div>
              </div>
            ))}
            {deptData?.departments.length === 0 && <div className="sm:col-span-2 xl:col-span-3"><EmptyState title="No departments" description="Create your first department." icon={<Building2 className="h-5 w-5" />} /></div>}
          </div>
        </TabsContent>

        <TabsContent value="designations" className="mt-4">
          <DataTable
            columns={[
              { key: "title", header: "Title", sortValue: (r) => r.title, render: (r) => <span className="font-medium">{r.title}</span> },
              { key: "level", header: "Level", sortValue: (r) => r.level, render: (r) => <span className="tabular-nums text-stone-500">L{r.level}</span> },
              { key: "dept", header: "Department", hideOnMobile: true, render: (r) => r.department?.name || <span className="text-stone-300">—</span> },
              { key: "count", header: "Employees", sortValue: (r) => r.employeeCount, render: (r) => <span className="tabular-nums">{r.employeeCount}</span> },
              { key: "actions", header: "", render: (r) => <div className="text-right"><Button variant="ghost" size="icon" className="h-7 w-7 text-stone-400 hover:text-rose-600" onClick={() => setDeleteTarget({ kind: "desig", id: r.id, name: r.title })} aria-label={`Delete ${r.title}`}><Trash2 className="h-3.5 w-3.5" /></Button></div> },
            ] as Column<DesigRow>[]}
            rows={desigData?.designations || []} pageSize={10}
            toolbar={<Button size="sm" variant="outline" className="border-stone-200" onClick={() => setDialog({ kind: "desig" })}><Plus className="mr-1.5 h-4 w-4" />Designation</Button>}
            emptyTitle="No designations"
          />
        </TabsContent>

        <TabsContent value="chart" className="mt-4">
          {chartLoading ? <LoadingRows rows={6} /> : (
            <div className="rounded-lg border border-stone-200 bg-white p-5">
              <p className="mb-4 text-sm text-stone-500">{chartData?.total} employees · reporting hierarchy</p>
              <div className="max-h-96 space-y-3 overflow-y-auto pr-1 custom-scrollbar">
                {renderChartLevel(chartData?.nodes || [], null, 0)}
              </div>
            </div>
          )}
        </TabsContent>

        <TabsContent value="shifts" className="mt-4">
          <div className="grid gap-4 sm:grid-cols-3">
            {shiftData?.shifts.map((s) => (
              <div key={s.id} className="group rounded-lg border border-stone-200 bg-white p-4">
                <div className="flex items-start justify-between">
                  <div className="flex items-center gap-2"><Clock className="h-4 w-4 text-emerald-700" /><p className="font-medium">{s.name}</p></div>
                  <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-300 group-hover:text-rose-500" onClick={() => setDeleteTarget({ kind: "shift", id: s.id, name: s.name })} aria-label={`Delete ${s.name}`}><Trash2 className="h-3.5 w-3.5" /></Button>
                </div>
                <p className="mt-2 text-sm text-stone-500">{s.startTime} – {s.endTime}</p>
                <p className="text-xs text-stone-400">{s.breakMinutes} min break · {s.graceMinutes} min grace</p>
              </div>
            ))}
            <button onClick={() => setDialog({ kind: "shift" })} className="flex min-h-[120px] flex-col items-center justify-center gap-2 rounded-lg border border-dashed border-stone-300 text-sm text-stone-500 hover:border-emerald-400 hover:text-emerald-700">
              <Plus className="h-5 w-5" />Add shift
            </button>
          </div>
        </TabsContent>

        <TabsContent value="holidays" className="mt-4">
          <DataTable
            columns={[
              { key: "date", header: "Date", sortValue: (r) => r.date, render: (r) => <span className="font-medium">{fmtDate(r.date)}</span> },
              { key: "name", header: "Holiday", render: (r) => r.name },
              { key: "type", header: "Type", render: (r) => <StatusBadge status={r.type === "PUBLIC" ? "ACTIVE" : r.type === "OPTIONAL" ? "DRAFT" : "HIGH"} label={r.type} /> },
              { key: "actions", header: "", render: (r) => <div className="text-right"><Button variant="ghost" size="icon" className="h-7 w-7 text-stone-400 hover:text-rose-600" onClick={() => setDeleteTarget({ kind: "holiday", id: r.id, name: r.name })} aria-label={`Delete ${r.name}`}><Trash2 className="h-3.5 w-3.5" /></Button></div> },
            ] as Column<HolidayRow>[]}
            rows={holidayData?.holidays || []} pageSize={12}
            toolbar={<Button size="sm" variant="outline" className="border-stone-200" onClick={() => setDialog({ kind: "holiday" })}><Plus className="mr-1.5 h-4 w-4" />Holiday</Button>}
            emptyTitle="No holidays configured"
          />
        </TabsContent>
      </Tabs>

      {/* create dialogs */}
      <SimpleCreateDialog dialog={dialog} onOpenChange={(v) => !v && setDialog(null)} employees={empList?.employees || []}
        onDone={() => { refreshDepts(); refreshDesigs(); refreshShifts(); refreshHolidays() }} />

      <ConfirmDialog open={!!deleteTarget} onOpenChange={(v) => !v && setDeleteTarget(null)} title={`Remove ${deleteTarget?.name}?`} description="This cannot be undone if the record has no dependencies." confirmLabel="Remove" destructive loading={working} onConfirm={doDelete} />
    </div>
  )
}

function renderChartLevel(nodes: Array<{ id: string; name: string; code: string; title: string; department: string | null; managerId: string | null }>, managerId: string | null, depth: number) {
  const children = nodes.filter((n) => n.managerId === managerId)
  if (children.length === 0 && depth > 0) return null
  return children.map((c) => (
    <div key={c.id} style={{ marginLeft: depth * 24 }}>
      <div className="flex items-center gap-2.5 rounded-md border border-stone-100 bg-stone-50/50 px-3 py-2">
        <EmployeeAvatar name={c.name} id={c.code} size="sm" />
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-medium">{c.name}</p>
          <p className="truncate text-xs text-stone-400">{c.title}{c.department ? ` · ${c.department}` : ""}</p>
        </div>
        <span className="text-[10px] text-stone-400">{c.code}</span>
      </div>
      {renderChartLevel(nodes, c.id, depth + 1)}
    </div>
  ))
}

function SimpleCreateDialog({ dialog, onOpenChange, employees, onDone }: {
  dialog: { kind: "dept" | "desig" | "shift" | "holiday" } | null; onOpenChange: (v: boolean) => void
  employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }>; onDone: () => void
}) {
  const [form, setForm] = useState<Record<string, string>>({})
  const [working, setWorking] = useState(false)
  if (!dialog) return null

  const set = (k: string, v: string) => setForm((f) => ({ ...f, [k]: v }))

  const submit = async () => {
    setWorking(true)
    try {
      if (dialog.kind === "dept") {
        await mutate("/api/v1/tenant/departments", "POST", { name: form.name, description: form.description || undefined })
        toast.success("Department created")
      } else if (dialog.kind === "desig") {
        await mutate("/api/v1/tenant/designations", "POST", { title: form.title, level: parseInt(form.level || "4"), departmentId: form.departmentId || null })
        toast.success("Designation created")
      } else if (dialog.kind === "shift") {
        await mutate("/api/v1/tenant/shifts", "POST", { name: form.name, startTime: form.startTime || "09:00", endTime: form.endTime || "18:00", breakMinutes: parseInt(form.breakMinutes || "45"), graceMinutes: parseInt(form.graceMinutes || "15") })
        toast.success("Shift created")
      } else if (dialog.kind === "holiday") {
        await mutate("/api/v1/tenant/holidays", "POST", { name: form.name, date: form.date, type: form.type || "PUBLIC" })
        toast.success("Holiday added")
      }
      onOpenChange(false)
      setForm({})
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{dialog.kind === "dept" ? "New department" : dialog.kind === "desig" ? "New designation" : dialog.kind === "shift" ? "New shift" : "New holiday"}</DialogTitle>
        </DialogHeader>
        <div className="grid gap-3.5 py-1">
          {dialog.kind === "dept" && (<>
            <div className="space-y-1"><Label>Name *</Label><Input value={form.name || ""} onChange={(e) => set("name", e.target.value)} className="border-stone-200" placeholder="Engineering" /></div>
            <div className="space-y-1"><Label>Description</Label><Input value={form.description || ""} onChange={(e) => set("description", e.target.value)} className="border-stone-200" /></div>
          </>)}
          {dialog.kind === "desig" && (<>
            <div className="space-y-1"><Label>Title *</Label><Input value={form.title || ""} onChange={(e) => set("title", e.target.value)} className="border-stone-200" placeholder="Senior Software Engineer" /></div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Level</Label><Input type="number" value={form.level || "4"} onChange={(e) => set("level", e.target.value)} className="border-stone-200" /></div>
              <div className="space-y-1"><Label>Department</Label><Input value={form.departmentId || ""} disabled placeholder="optional" className="border-stone-200" /></div>
            </div>
          </>)}
          {dialog.kind === "shift" && (<>
            <div className="space-y-1"><Label>Name *</Label><Input value={form.name || ""} onChange={(e) => set("name", e.target.value)} className="border-stone-200" placeholder="General (9–6)" /></div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Start</Label><Input type="time" value={form.startTime || "09:00"} onChange={(e) => set("startTime", e.target.value)} className="border-stone-200" /></div>
              <div className="space-y-1"><Label>End</Label><Input type="time" value={form.endTime || "18:00"} onChange={(e) => set("endTime", e.target.value)} className="border-stone-200" /></div>
            </div>
          </>)}
          {dialog.kind === "holiday" && (<>
            <div className="space-y-1"><Label>Name *</Label><Input value={form.name || ""} onChange={(e) => set("name", e.target.value)} className="border-stone-200" placeholder="Diwali" /></div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Date *</Label><Input type="date" value={form.date || ""} onChange={(e) => set("date", e.target.value)} className="border-stone-200" /></div>
              <div className="space-y-1">
                <Label>Type</Label>
                <Select value={form.type || "PUBLIC"} onValueChange={(v) => set("type", v)}>
                  <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                  <SelectContent><SelectItem value="PUBLIC">Public</SelectItem><SelectItem value="OPTIONAL">Optional</SelectItem><SelectItem value="COMPANY">Company</SelectItem></SelectContent>
                </Select>
              </div>
            </div>
          </>)}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Create</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- Workspace users (team) ----------------
interface TeamUserRow {
  id: string; email: string; name: string; role: string; status: string; lastLoginAt: string | null
  employee: { firstName: string; lastName: string; employeeCode: string } | null; hasTempPassword: boolean
}

export function TeamPage({ currentUserId }: { currentUserId: string }) {
  const { data, loading, error, refresh } = useApi<{ users: TeamUserRow[] }>("/api/v1/tenant/team")
  const { data: empList } = useApi<{ employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string; email: string | null }> }>("/api/v1/tenant/employees?pageSize=200")
  const [inviteOpen, setInviteOpen] = useState(false)
  const [form, setForm] = useState({ email: "", name: "", role: "EMPLOYEE", employeeId: "" })
  const [working, setWorking] = useState(false)
  const [confirm, setConfirm] = useState<{ title: string; desc: string; run: () => Promise<void> } | null>(null)

  const invite = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ inviteMessage: string }>("/api/v1/tenant/team", "POST", { ...form, employeeId: form.employeeId || null })
      toast.info("Invitation created", { description: res.inviteMessage, duration: 10000 })
      setInviteOpen(false)
      setForm({ email: "", name: "", role: "EMPLOYEE", employeeId: "" })
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  const updateUser = async (userId: string, payload: Record<string, unknown>, successMsg: string) => {
    try {
      const res = await mutate<{ message?: string; tempPassword?: string }>("/api/v1/tenant/team", "PATCH", { userId, ...payload })
      if (res.tempPassword) toast.info("Password reset", { description: `Temporary password: ${res.tempPassword}`, duration: 10000 })
      else toast.success(successMsg)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    }
  }

  const columns: Column<TeamUserRow>[] = [
    { key: "name", header: "User", sortValue: (r) => r.name, render: (r) => (
      <div className="flex items-center gap-2.5">
        <EmployeeAvatar name={r.name} id={r.id} size="sm" />
        <div><p className="font-medium">{r.name}{r.id === currentUserId && <span className="ml-1.5 text-[10px] font-normal text-stone-400">(you)</span>}</p><p className="text-xs text-stone-400">{r.email}</p></div>
      </div>
    ) },
    {
      key: "role", header: "Role", render: (r) => (
        <Select value={r.role} onValueChange={(v) => updateUser(r.id, { role: v }, "Role updated")} disabled={r.role === "OWNER"}>
          <SelectTrigger className="h-8 w-[170px] border-stone-200 text-sm"><SelectValue /></SelectTrigger>
          <SelectContent>
            {(["HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE"] as const).map((role) => (
              <SelectItem key={role} value={role}>{ROLE_LABELS[role]}</SelectItem>
            ))}
          </SelectContent>
        </Select>
      ),
    },
    { key: "status", header: "Status", render: (r) => <StatusBadge status={r.status} /> },
    { key: "employee", header: "Linked employee", hideOnMobile: true, render: (r) => r.employee ? `${r.employee.firstName} ${r.employee.lastName}` : <span className="text-stone-300">—</span> },
    { key: "lastLogin", header: "Last login", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.lastLoginAt ? fmtDateTime(r.lastLoginAt) : "never"}</span> },
    { key: "actions", header: "", render: (r) => (
      <div className="flex justify-end gap-1.5">
        <Button variant="outline" size="sm" className="h-7 text-xs" onClick={() => setConfirm({ title: `Reset password for ${r.email}?`, desc: "Sessions are terminated and a temporary password is generated.", run: async () => { await updateUser(r.id, { resetPassword: true }, "Password reset") } })}><KeyRound className="mr-1 h-3.5 w-3.5" />Reset</Button>
        {r.role !== "OWNER" && (
          <Button variant="outline" size="sm" className="h-7 text-xs" onClick={() => setConfirm({ title: `${r.status === "ACTIVE" ? "Suspend" : "Reactivate"} ${r.name}?`, desc: r.status === "ACTIVE" ? "Their access is revoked immediately." : "They regain access.", run: async () => { await updateUser(r.id, { status: r.status === "ACTIVE" ? "SUSPENDED" : "ACTIVE" }, "Status updated") } })}>
            {r.status === "ACTIVE" ? "Suspend" : "Activate"}
          </Button>
        )}
      </div>
    ), className: "text-right" },
  ]

  return (
    <div className="space-y-5">
      <PageHeader title="Workspace users" description="Accounts that can sign in to this organization's HRMS, with their roles." breadcrumbs={["Admin", "Workspace users"]}
        actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setInviteOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Invite user</Button>} />
      <DataTable columns={columns} rows={data?.users || []} loading={loading} error={error} onRetry={refresh} searchKeys={(r) => `${r.name} ${r.email} ${r.role}`} pageSize={10} emptyTitle="No users" />

      <Dialog open={inviteOpen} onOpenChange={setInviteOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader><DialogTitle>Invite workspace user</DialogTitle></DialogHeader>
          <div className="grid gap-3.5 py-1">
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Name *</Label><Input value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} className="border-stone-200" /></div>
              <div className="space-y-1"><Label>Email *</Label><Input type="email" value={form.email} onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))} className="border-stone-200" /></div>
            </div>
            <div className="space-y-1">
              <Label>Role</Label>
              <Select value={form.role} onValueChange={(v) => setForm((f) => ({ ...f, role: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {(["HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE"] as const).map((role) => (
                    <SelectItem key={role} value={role}>{ROLE_LABELS[role]}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label>Link to employee record <span className="text-stone-400">(optional — required for ESS)</span></Label>
              <Select value={form.employeeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v, email: empList?.employees.find((x) => x.id === v)?.email || f.email }))}>
                <SelectTrigger className="border-stone-200"><SelectValue placeholder="None" /></SelectTrigger>
                <SelectContent className="max-h-56">
                  {empList?.employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName} ({e.employeeCode})</SelectItem>)}
                </SelectContent>
              </Select>
            </div>
            <p className="text-xs text-stone-400">An invitation email with a temporary password is generated (simulated in the sandbox and shown to you).</p>
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setInviteOpen(false)} disabled={working}>Cancel</Button>
            <Button onClick={invite} disabled={working || !form.email || !form.name} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}<Mail className="mr-2 h-4 w-4" />Invite</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog open={!!confirm} onOpenChange={(v) => !v && setConfirm(null)} title={confirm?.title || ""} description={confirm?.desc} confirmLabel="Confirm" loading={working}
        onConfirm={async () => { if (confirm) { setWorking(true); await confirm.run(); setWorking(false); setConfirm(null) } }} />
    </div>
  )
}

// ---------------- Organization settings ----------------
interface SettingsData {
  tenant: { name: string; slug: string; ownerEmail: string; branding: { logoText?: string } }
  settings: { workHoursPerDay?: number; weekStart?: string; workDays?: string[]; fiscalYearStart?: string; address?: string; employeeCodePrefix?: string }
}

export function SettingsPage() {
  const { data, loading, error, refresh } = useApi<SettingsData>("/api/v1/tenant/settings")
  const [form, setForm] = useState<{ orgName: string; workHoursPerDay: number; fiscalYearStart: string; address: string; employeeCodePrefix: string } | null>(null)
  const [saving, setSaving] = useState(false)
  if (data && !form) {
    setForm({ orgName: data.tenant.name, workHoursPerDay: data.settings.workHoursPerDay || 8, fiscalYearStart: data.settings.fiscalYearStart || "APRIL", address: data.settings.address || "", employeeCodePrefix: data.settings.employeeCodePrefix || "" })
  }
  if (loading && !form) return <LoadingRows rows={6} />
  if (error || !form || !data) return <div className="p-6"><EmptyState title={error || "Failed to load"} /></div>

  const save = async () => {
    setSaving(true)
    try {
      await mutate("/api/v1/tenant/settings", "PATCH", { orgName: form.orgName, workHoursPerDay: form.workHoursPerDay, fiscalYearStart: form.fiscalYearStart, address: form.address, employeeCodePrefix: form.employeeCodePrefix })
      toast.success("Settings saved")
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="max-w-2xl space-y-5">
      <PageHeader title="Organization settings" description="Company profile and workspace defaults." breadcrumbs={["Admin", "Settings"]} />
      <div className="space-y-4 rounded-lg border border-stone-200 bg-white p-5">
        <div className="space-y-1"><Label>Organization name</Label><Input value={form.orgName} onChange={(e) => setForm({ ...form, orgName: e.target.value })} className="border-stone-200" /></div>
        <div className="grid grid-cols-2 gap-3">
          <div className="space-y-1"><Label>Employee code prefix</Label><Input value={form.employeeCodePrefix} onChange={(e) => setForm({ ...form, employeeCodePrefix: e.target.value.toUpperCase() })} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Work hours / day</Label><Input type="number" value={form.workHoursPerDay} onChange={(e) => setForm({ ...form, workHoursPerDay: +e.target.value })} className="border-stone-200" /></div>
        </div>
        <div className="space-y-1">
          <Label>Fiscal year starts</Label>
          <Select value={form.fiscalYearStart} onValueChange={(v) => setForm({ ...form, fiscalYearStart: v })}>
            <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
            <SelectContent><SelectItem value="APRIL">April (India)</SelectItem><SelectItem value="JANUARY">January</SelectItem></SelectContent>
          </Select>
        </div>
        <div className="space-y-1"><Label>Registered address</Label><Input value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} className="border-stone-200" /></div>
        <div className="flex items-center justify-between rounded-md bg-stone-50 px-3 py-2.5 text-sm ring-1 ring-inset ring-stone-200">
          <span className="flex items-center gap-2 text-stone-600"><Network className="h-4 w-4" />Workspace address</span>
          <code className="text-xs text-stone-500">{data.tenant.slug}.meridianhr.io</code>
        </div>
        <div className="flex justify-end">
          <Button onClick={save} disabled={saving} className="bg-emerald-700 hover:bg-emerald-800">{saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save settings</Button>
        </div>
      </div>
    </div>
  )
}
