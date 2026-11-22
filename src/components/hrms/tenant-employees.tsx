"use client"
// Employee management — directory, CRUD, CSV import/export, detail with tabs.
import { useRef, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { useApi, mutate, upload, ApiClientError } from "@/lib/client/api"
import { fmtDate, fmtDateTime, money } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, EmployeeAvatar, ConfirmDialog, StatCard, LoadingRows, EmptyState, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Plus, Download, Upload, Loader2, Trash2, Users, FileText, Phone, Mail, MapPin, CalendarDays, ShieldAlert, Wallet } from "lucide-react"

const STATUSES = ["ACTIVE", "PROBATION", "NOTICE_PERIOD", "EXITED", "TERMINATED"]
const TYPES = ["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"]

interface EmployeeRow {
  id: string; employeeCode: string; firstName: string; lastName: string; email: string | null; phone: string | null
  joiningDate: string; employmentStatus: string; employmentType: string; workLocation: string | null
  department: { name: string } | null; designation: { title: string } | null
  manager: { firstName: string; lastName: string } | null
}

interface EmpFormData {
  firstName: string; lastName: string; email: string; phone: string; dob: string; gender: string
  departmentId: string; designationId: string; managerId: string; joiningDate: string
  employmentStatus: string; employmentType: string; workLocation: string
}

const emptyForm: EmpFormData = { firstName: "", lastName: "", email: "", phone: "", dob: "", gender: "", departmentId: "", designationId: "", managerId: "", joiningDate: "", employmentStatus: "ACTIVE", employmentType: "FULL_TIME", workLocation: "" }

export function EmployeeListPage({ onOpen }: { onOpen: (id: string) => void }) {
  const { data, loading, error, refresh } = useApi<{
    total: number; employees: EmployeeRow[]
    departments: Array<{ id: string; name: string }>; designations: Array<{ id: string; title: string }>
  }>("/api/v1/tenant/employees?pageSize=200")
  const [createOpen, setCreateOpen] = useState(false)
  const [importOpen, setImportOpen] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<EmployeeRow | null>(null)
  const [working, setWorking] = useState(false)

  const doDelete = async () => {
    if (!deleteTarget) return
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>(`/api/v1/tenant/employees/${deleteTarget.id}`, "DELETE")
      toast.success(res.message)
      setDeleteTarget(null)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  const columns: Column<EmployeeRow>[] = [
    {
      key: "name", header: "Employee", sortValue: (r) => `${r.firstName} ${r.lastName}`,
      render: (r) => (
        <div className="flex items-center gap-2.5">
          <EmployeeAvatar name={`${r.firstName} ${r.lastName}`} id={r.employeeCode} size="sm" />
          <div className="min-w-0">
            <p className="truncate font-medium text-stone-900">{r.firstName} {r.lastName}</p>
            <p className="text-xs text-stone-400">{r.employeeCode}</p>
          </div>
        </div>
      ),
    },
    { key: "designation", header: "Designation", hideOnMobile: true, render: (r) => r.designation?.title || <span className="text-stone-300">—</span> },
    { key: "department", header: "Department", sortValue: (r) => r.department?.name || "", render: (r) => r.department?.name || <span className="text-stone-300">—</span> },
    { key: "status", header: "Status", sortValue: (r) => r.employmentStatus, render: (r) => <StatusBadge status={r.employmentStatus} /> },
    { key: "joining", header: "Joined", sortValue: (r) => r.joiningDate, hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{fmtDate(r.joiningDate)}</span> },
    { key: "email", header: "Contact", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.email || "—"}</span> },
    { key: "actions", header: "", render: (r) => (
      <div className="flex justify-end">
        <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-400 hover:text-rose-600" onClick={(ev) => { ev.stopPropagation(); setDeleteTarget(r) }} aria-label={`Delete ${r.firstName}`}>
          <Trash2 className="h-3.5 w-3.5" />
        </Button>
      </div>
    ), className: "text-right" },
  ]

  const rows = data?.employees || []
  return (
    <div className="space-y-5">
      <PageHeader
        title="Employees"
        description="The complete directory of your organization."
        breadcrumbs={["People", "Employees"]}
        actions={
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setImportOpen(true)}><Upload className="mr-1.5 h-4 w-4" />Import CSV</Button>
            <Button variant="outline" size="sm" className="border-stone-200" onClick={() => window.open("/api/v1/tenant/employees/export", "_blank")}><Download className="mr-1.5 h-4 w-4" />Export</Button>
            <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Add employee</Button>
          </div>
        }
      />
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <StatCard label="Total" value={rows.length} icon={<Users className="h-5 w-5" />} />
        <StatCard label="Active" value={rows.filter((r) => r.employmentStatus === "ACTIVE").length} tone="positive" />
        <StatCard label="Probation" value={rows.filter((r) => r.employmentStatus === "PROBATION").length} tone="warning" />
        <StatCard label="Departments" value={data?.departments.length || 0} />
      </div>
      <DataTable
        columns={columns} rows={rows} loading={loading} error={error} onRetry={refresh} onRowClick={onOpen} pageSize={12}
        searchKeys={(r) => `${r.firstName} ${r.lastName} ${r.employeeCode} ${r.email || ""} ${r.department?.name || ""}`}
        filters={[
          { key: "employmentStatus", label: "status", options: STATUSES.map((s) => ({ value: s, label: s.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) })) },
          ...(data ? [{ key: "department", label: "department", options: data.departments.map((d) => ({ value: d.name, label: d.name })) }] : []),
        ]}
        emptyTitle="No employees yet" emptyDescription="Add your first employee or import a CSV."
        emptyAction={<Button size="sm" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Add employee</Button>}
      />

      <EmployeeFormDialog open={createOpen} onOpenChange={setCreateOpen} mode="create" departments={data?.departments || []} designations={data?.designations || []} employees={rows} onDone={refresh} />
      <ImportDialog open={importOpen} onOpenChange={setImportOpen} onDone={refresh} />

      <ConfirmDialog
        open={!!deleteTarget} onOpenChange={(v) => !v && setDeleteTarget(null)}
        title={`Exit ${deleteTarget?.firstName} ${deleteTarget?.lastName}?`}
        description="The employee is marked as exited (soft-deleted) and their workspace login is suspended. This is recoverable by an administrator."
        confirmLabel="Confirm exit" destructive loading={working} onConfirm={doDelete}
      />
    </div>
  )
}

// ---------------- create / edit dialog ----------------
export function EmployeeFormDialog({ open, onOpenChange, mode, initial, departments, designations, employees, onDone }: {
  open: boolean; onOpenChange: (v: boolean) => void; mode: "create" | "edit"
  initial?: Partial<EmpFormData> & { id?: string }
  departments: Array<{ id: string; name: string }>; designations: Array<{ id: string; title: string }>
  employees: Array<{ id: string; firstName: string; lastName: string }>
  onDone: () => void
}) {
  const [form, setForm] = useState<EmpFormData>({ ...emptyForm, ...initial })
  const [saving, setSaving] = useState(false)
  const [lastId, setLastId] = useState<string | undefined>(undefined)
  if (open && initial?.id !== lastId) {
    setLastId(initial?.id)
    setForm({ ...emptyForm, ...initial } as EmpFormData)
  }

  const set = (k: keyof EmpFormData, v: string) => setForm((f) => ({ ...f, [k]: v }))

  const submit = async () => {
    setSaving(true)
    try {
      const payload = {
        ...form,
        email: form.email,
        phone: form.phone || null, dob: form.dob || null, gender: form.gender || null,
        departmentId: form.departmentId || null, designationId: form.designationId || null, managerId: form.managerId || null,
        workLocation: form.workLocation || null,
      }
      if (mode === "create") {
        await mutate("/api/v1/tenant/employees", "POST", payload)
        toast.success(`${form.firstName} ${form.lastName} added to your organization`)
      } else {
        await mutate(`/api/v1/tenant/employees/${initial?.id}`, "PATCH", payload)
        toast.success("Employee updated")
      }
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setSaving(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader><DialogTitle>{mode === "create" ? "Add employee" : `Edit — ${initial?.firstName} ${initial?.lastName}`}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1 sm:grid-cols-2">
          <div className="space-y-1"><Label>First name *</Label><Input value={form.firstName} onChange={(e) => set("firstName", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Last name *</Label><Input value={form.lastName} onChange={(e) => set("lastName", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Work email *</Label><Input type="email" value={form.email} onChange={(e) => set("email", e.target.value)} className="border-stone-200" disabled={mode === "edit"} /></div>
          <div className="space-y-1"><Label>Phone</Label><Input value={form.phone} onChange={(e) => set("phone", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Date of birth</Label><Input type="date" value={form.dob} onChange={(e) => set("dob", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1">
            <Label>Gender</Label>
            <Select value={form.gender || undefined} onValueChange={(v) => set("gender", v)}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent><SelectItem value="MALE">Male</SelectItem><SelectItem value="FEMALE">Female</SelectItem><SelectItem value="OTHER">Other</SelectItem></SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label>Department</Label>
            <Select value={form.departmentId || undefined} onValueChange={(v) => set("departmentId", v)}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent>{departments.map((d) => <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label>Designation</Label>
            <Select value={form.designationId || undefined} onValueChange={(v) => set("designationId", v)}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent>{designations.map((d) => <SelectItem key={d.id} value={d.id}>{d.title}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label>Reporting manager</Label>
            <Select value={form.managerId || undefined} onValueChange={(v) => set("managerId", v)}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent className="max-h-56">
                {employees.filter((e) => e.id !== initial?.id).map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label>Work location</Label><Input value={form.workLocation} onChange={(e) => set("workLocation", e.target.value)} className="border-stone-200" placeholder="Bengaluru / Remote" /></div>
          <div className="space-y-1"><Label>Joining date *</Label><Input type="date" value={form.joiningDate} onChange={(e) => set("joiningDate", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1">
            <Label>Employment type</Label>
            <Select value={form.employmentType} onValueChange={(v) => set("employmentType", v)}>
              <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent>{TYPES.map((t) => <SelectItem key={t} value={t}>{t.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label>Employment status</Label>
            <Select value={form.employmentStatus} onValueChange={(v) => set("employmentStatus", v)}>
              <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent>{STATUSES.map((s) => <SelectItem key={s} value={s}>{s.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}</SelectItem>)}</SelectContent>
            </Select>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={saving}>Cancel</Button>
          <Button onClick={submit} disabled={saving || !form.firstName || !form.lastName || !form.email || !form.joiningDate} className="bg-emerald-700 hover:bg-emerald-800">
            {saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}{mode === "create" ? "Add employee" : "Save changes"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- CSV import ----------------
function ImportDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [csv, setCsv] = useState("")
  const [result, setResult] = useState<{ created: number; failed: number; errors: Array<{ row: number; error: string }> } | null>(null)
  const [working, setWorking] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  const submit = async () => {
    setWorking(true)
    setResult(null)
    try {
      const res = await mutate<{ created: number; failed: number; errors: Array<{ row: number; error: string }> }>("/api/v1/tenant/employees/import", "POST", { csv })
      setResult(res)
      if (res.created > 0) { toast.success(`Imported ${res.created} employees`); onDone() }
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Import failed")
    } finally {
      setWorking(false)
    }
  }

  const onFile = async (f: File) => {
    const text = await f.text()
    setCsv(text.slice(0, 200000))
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-xl">
        <DialogHeader><DialogTitle>Import employees from CSV</DialogTitle></DialogHeader>
        <div className="space-y-3 py-1">
          <p className="text-sm text-stone-500">Required columns: <code className="rounded bg-stone-100 px-1 text-xs">firstName,lastName,email,joiningDate</code>. Optional: <code className="rounded bg-stone-100 px-1 text-xs">department,designation,employmentType,workLocation,phone</code></p>
          <div>
            <input ref={fileRef} type="file" accept=".csv,text/csv" className="hidden" onChange={(e) => { const f = e.target.files?.[0]; if (f) onFile(f) }} />
            <Button variant="outline" className="border-stone-200" onClick={() => fileRef.current?.click()}><Upload className="mr-2 h-4 w-4" />Choose CSV file</Button>
          </div>
          <textarea
            value={csv}
            onChange={(e) => setCsv(e.target.value)}
            placeholder={"firstName,lastName,email,joiningDate,department\nPriya,Sharma,priya@acme.com,2025-01-15,Engineering"}
            rows={6}
            className="w-full rounded-md border border-stone-200 bg-white p-3 font-mono text-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
          />
          {result && (
            <div className={`rounded-md p-3 text-sm ring-1 ring-inset ${result.failed === 0 ? "bg-emerald-50 text-emerald-800 ring-emerald-600/20" : "bg-amber-50 text-amber-800 ring-amber-600/20"}`}>
              <p className="font-medium">Created {result.created}, failed {result.failed}</p>
              {result.errors.slice(0, 5).map((er, i) => <p key={i} className="text-xs">Row {er.row}: {er.error}</p>)}
            </div>
          )}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Close</Button>
          <Button onClick={submit} disabled={working || !csv.trim()} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Import</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- employee detail ----------------
interface EmpDetail {
  employee: EmployeeRow & { dob: string | null; gender: string | null; address: string | null; bloodGroup: string | null; maritalStatus: string | null; emergencyContact: { name?: string; relation?: string; phone?: string }; assets: Array<{ date: string; title: string; detail?: string }> }
  department: { name: string } | null
  designation: { title: string } | null
  manager: { id: string; firstName: string; lastName: string; employeeCode: string } | null
  reports: Array<{ id: string; firstName: string; lastName: string; employeeCode: string; designation: { title: string } | null }>
  salary: { grossMonthly: number; basicPercent: number; hraPercent: number; effectiveFrom: string } | null
  payslips: Array<{ id: string; payrollRunId: string; netPay: number; payrollRun: { period: string; status: string } }>
  goals: Array<{ id: string; title: string; progress: number; status: string }>
  reviews: Array<{ id: string; cycle: string; status: string; overallRating: number | null; managerRating: number | null; selfRating: number | null; dueDate: string | null; strengths: string | null; improvements: string | null; summary: string | null }>
  leaveRequests: Array<{ id: string; startDate: string; endDate: string; days: number; status: string; leaveType: { name: string; code: string }; reason: string | null }>
  balances: Array<{ id: string; entitled: number; used: number; leaveType: { name: string; code: string } }>
  attStats: Array<{ status: string; count: number }>
}

export function EmployeeDetailPage({ id, onBack, role }: { id: string; onBack: () => void; role: string }) {
  const { data, loading, error, refresh } = useApi<EmpDetail>(`/api/v1/tenant/employees/${id}`)
  const [editOpen, setEditOpen] = useState(false)
  const { data: listData } = useApi<{ employees: EmployeeRow[]; departments: Array<{ id: string; name: string }>; designations: Array<{ id: string; title: string }> }>(`/api/v1/tenant/employees?pageSize=200`)

  if (loading) return <LoadingRows rows={8} />
  if (error || !data) return <div className="p-6"><EmptyState title={error || "Employee not found"} /></div>

  const e = data.employee
  const canSeeSalary = data.salary != null
  const att30 = data.attStats.reduce((s, a) => s + a.count, 0)
  const present30 = data.attStats.find((a) => a.status === "PRESENT" || a.status === "LATE")?.count || 0

  return (
    <div className="space-y-5">
      <button onClick={onBack} className="inline-flex items-center gap-1.5 text-sm text-stone-500 hover:text-stone-900"><CalendarDays className="hidden" />← All employees</button>

      <div className="rounded-xl border border-stone-200 bg-white p-5 sm:p-6">
        <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-center gap-4">
            <EmployeeAvatar name={`${e.firstName} ${e.lastName}`} id={e.employeeCode} size="lg" />
            <div>
              <h1 className="text-xl font-semibold">{e.firstName} {e.lastName}</h1>
              <p className="text-sm text-stone-500">{e.employeeCode} · {data.designation?.title || "—"} · {data.department?.name || "—"}</p>
              <div className="mt-1.5 flex flex-wrap gap-1.5"><StatusBadge status={e.employmentStatus} /> <StatusBadge status={e.employmentType} label={e.employmentType.replace(/_/g, " ")} /></div>
            </div>
          </div>
          <div className="flex gap-2">
            <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setEditOpen(true)}>Edit profile</Button>
          </div>
        </div>
        <div className="mt-5 grid grid-cols-2 gap-x-6 gap-y-3 border-t border-stone-100 pt-4 text-sm sm:grid-cols-4">
          <div><p className="flex items-center gap-1.5 text-xs text-stone-400"><Mail className="h-3.5 w-3.5" />Email</p><p className="mt-0.5 truncate">{e.email || "—"}</p></div>
          <div><p className="flex items-center gap-1.5 text-xs text-stone-400"><Phone className="h-3.5 w-3.5" />Phone</p><p className="mt-0.5">{e.phone || "—"}</p></div>
          <div><p className="flex items-center gap-1.5 text-xs text-stone-400"><MapPin className="h-3.5 w-3.5" />Location</p><p className="mt-0.5">{e.workLocation || "—"}</p></div>
          <div><p className="flex items-center gap-1.5 text-xs text-stone-400"><CalendarDays className="h-3.5 w-3.5" />Joined</p><p className="mt-0.5">{fmtDate(e.joiningDate)}</p></div>
          <div><p className="text-xs text-stone-400">Manager</p><p className="mt-0.5">{data.manager ? `${data.manager.firstName} ${data.manager.lastName}` : "—"}</p></div>
          <div><p className="text-xs text-stone-400">Direct reports</p><p className="mt-0.5">{data.reports.length}</p></div>
          <div><p className="text-xs text-stone-400">DOB</p><p className="mt-0.5">{fmtDate(e.dob)}</p></div>
          <div><p className="text-xs text-stone-400">Emergency contact</p><p className="mt-0.5">{e.emergencyContact?.name ? `${e.emergencyContact.name} (${e.emergencyContact.relation || "—"}) ${e.emergencyContact.phone || ""}` : "—"}</p></div>
        </div>
      </div>

      <Tabs defaultValue="attendance">
        <TabsList className="h-auto flex-wrap">
          <TabsTrigger value="attendance">Attendance</TabsTrigger>
          <TabsTrigger value="leave">Leave</TabsTrigger>
          {canSeeSalary && <TabsTrigger value="salary">Salary</TabsTrigger>}
          <TabsTrigger value="performance">Performance</TabsTrigger>
          <TabsTrigger value="history">History</TabsTrigger>
        </TabsList>

        <TabsContent value="attendance" className="mt-4 space-y-4">
          <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
            <StatCard label="Records (30d)" value={att30} />
            <StatCard label="Present/Late (30d)" value={present30} tone="positive" />
            {data.attStats.filter((a) => a.status === "ABSENT" || a.status === "LEAVE").map((a) => (
              <StatCard key={a.status} label={`${a.status.toLowerCase()} (30d)`} value={a.count} tone={a.status === "ABSENT" ? "danger" : "warning"} />
            ))}
          </div>
        </TabsContent>

        <TabsContent value="leave" className="mt-4 space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="rounded-lg border border-stone-200 bg-white p-5">
              <h3 className="mb-3 text-sm font-semibold">Balances {new Date().getFullYear()}</h3>
              <ul className="space-y-2">
                {data.balances.map((b) => (
                  <li key={b.id} className="flex items-center justify-between text-sm">
                    <span>{b.leaveType.name}</span>
                    <span className="tabular-nums text-stone-500">{b.entitled - b.used} / {b.entitled} remaining</span>
                  </li>
                ))}
                {data.balances.length === 0 && <li className="text-sm text-stone-400">No balances</li>}
              </ul>
            </div>
            <div className="rounded-lg border border-stone-200 bg-white p-5">
              <h3 className="mb-3 text-sm font-semibold">Recent requests</h3>
              <ul className="space-y-1.5">
                {data.leaveRequests.map((r) => (
                  <li key={r.id} className="flex items-center justify-between gap-2 text-sm">
                    <span className="truncate">{r.leaveType.code} · {r.days}d · {fmtDate(r.startDate)}</span>
                    <StatusPill status={r.status} />
                  </li>
                ))}
                {data.leaveRequests.length === 0 && <li className="text-sm text-stone-400">No requests</li>}
              </ul>
            </div>
          </div>
        </TabsContent>

        {canSeeSalary && data.salary && (
          <TabsContent value="salary" className="mt-4">
            <div className="rounded-lg border border-stone-200 bg-white p-5">
              <h3 className="mb-1 flex items-center gap-2 text-sm font-semibold"><Wallet className="h-4 w-4 text-emerald-700" />Current salary structure</h3>
              <p className="mb-4 text-xs text-stone-400">Effective from {fmtDate(data.salary.effectiveFrom)} · visible to payroll roles only</p>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
                <div><p className="text-xs text-stone-400">Gross monthly</p><p className="mt-0.5 text-lg font-semibold tabular-nums">{money(data.salary.grossMonthly)}</p></div>
                <div><p className="text-xs text-stone-400">Basic</p><p className="mt-0.5 text-lg font-semibold tabular-nums">{data.salary.basicPercent}%</p></div>
                <div><p className="text-xs text-stone-400">HRA</p><p className="mt-0.5 text-lg font-semibold tabular-nums">{data.salary.hraPercent}%</p></div>
                <div><p className="text-xs text-stone-400">Payslips</p><p className="mt-0.5 text-lg font-semibold tabular-nums">{data.payslips.length}</p></div>
              </div>
              {data.payslips.length > 0 && (
                <ul className="mt-4 divide-y divide-stone-100 border-t border-stone-100">
                  {data.payslips.map((p) => (
                    <li key={p.id} className="flex items-center justify-between py-2 text-sm">
                      <span>{new Date(p.payrollRun.period + "-01").toLocaleDateString("en-IN", { month: "long", year: "numeric" })}</span>
                      <span className="flex items-center gap-3"><StatusPill status={p.payrollRun.status} /><span className="font-medium tabular-nums">{money(p.netPay)}</span></span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </TabsContent>
        )}

        <TabsContent value="performance" className="mt-4 grid gap-4 sm:grid-cols-2">
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-3 text-sm font-semibold">Reviews</h3>
            <ul className="space-y-2.5">
              {data.reviews.map((r) => (
                <li key={r.id} className="rounded-md border border-stone-100 p-3">
                  <div className="flex items-center justify-between"><span className="text-sm font-medium">{r.cycle}</span><StatusPill status={r.status} /></div>
                  <div className="mt-1 flex gap-3 text-xs text-stone-500">
                    {r.overallRating && <span>Overall: {r.overallRating}/5</span>}
                    {r.dueDate && <span>Due {fmtDate(r.dueDate)}</span>}
                  </div>
                </li>
              ))}
              {data.reviews.length === 0 && <li className="text-sm text-stone-400">No reviews yet</li>}
            </ul>
          </div>
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-3 text-sm font-semibold">Goals</h3>
            <ul className="space-y-2.5">
              {data.goals.map((g) => (
                <li key={g.id} className="text-sm">
                  <div className="flex items-center justify-between gap-2"><span className="truncate">{g.title}</span><StatusPill status={g.status} /></div>
                  <div className="mt-1 h-1.5 rounded-full bg-stone-100"><div className="h-1.5 rounded-full bg-teal-600" style={{ width: `${g.progress}%` }} /></div>
                </li>
              ))}
              {data.goals.length === 0 && <li className="text-sm text-stone-400">No goals assigned</li>}
            </ul>
          </div>
        </TabsContent>

        <TabsContent value="history" className="mt-4">
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-3 text-sm font-semibold">Employment history</h3>
            <ul className="space-y-2.5">
              {e.assets.map((h, i) => (
                <li key={i} className="flex gap-3 text-sm">
                  <span className="mt-1.5 h-2 w-2 shrink-0 rounded-full bg-stone-300" />
                  <div><p className="font-medium">{h.title}</p><p className="text-xs text-stone-400">{fmtDateTime(h.date)}{h.detail ? ` · ${h.detail}` : ""}</p></div>
                </li>
              ))}
              {e.assets.length === 0 && <li className="text-sm text-stone-400">No history entries</li>}
            </ul>
          </div>
        </TabsContent>
      </Tabs>

      <EmployeeFormDialog
        open={editOpen} onOpenChange={setEditOpen} mode="edit"
        initial={{ id: e.id, firstName: e.firstName, lastName: e.lastName, email: e.email || "", phone: e.phone || "", dob: e.dob || "", gender: e.gender || "", departmentId: listData?.departments.find((d) => d.name === data.department?.name)?.id || "", designationId: listData?.designations.find((d) => d.title === data.designation?.title)?.id || "", managerId: data.manager?.id || "", joiningDate: e.joiningDate, employmentStatus: e.employmentStatus, employmentType: e.employmentType, workLocation: e.workLocation || "" }}
        departments={listData?.departments || []} designations={listData?.designations || []} employees={listData?.employees || []}
        onDone={refresh}
      />
    </div>
  )
}

void FileText
void ShieldAlert
