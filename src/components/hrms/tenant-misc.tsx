"use client"
// Announcements, documents, reports, notifications, tenant audit logs
import { useRef, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Textarea } from "@/components/ui/textarea"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { useApi, mutate, upload, ApiClientError } from "@/lib/client/api"
import { fmtDate, fmtDateTime, money, compactMoney } from "@/lib/client/format"
import { PageHeader, StatCard, DataTable, EmptyState, LoadingRows, ConfirmDialog, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Megaphone, Plus, Loader2, FolderOpen, Upload, Download, Trash2, ScrollText, Bell, FileText, BarChart3, Users, Wallet, CalendarCheck, UserSearch, TrendingDown } from "lucide-react"
import { Bar, BarChart, CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"

// ---------------- Announcements ----------------
interface AnnRow { id: string; title: string; body: string; audience: string; priority: string; publishedAt: string | null; createdAt: string; department: { name: string } | null; createdBy: string | null }

export function AnnouncementsPage({ role }: { role: string }) {
  const canManage = ["OWNER", "HR_ADMIN", "HR_MANAGER"].includes(role)
  const { data, loading, error, refresh } = useApi<{ total: number; announcements: AnnRow[] }>("/api/v1/tenant/announcements?pageSize=50")
  const [createOpen, setCreateOpen] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<AnnRow | null>(null)

  return (
    <div className="space-y-5">
      <PageHeader title="Announcements" description="Company-wide and department communications." breadcrumbs={["Communicate", "Announcements"]}
        actions={canManage && <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />New announcement</Button>} />

      {loading ? <LoadingRows rows={5} /> : error ? <EmptyState title={error} /> : (
        <div className="grid gap-4 lg:grid-cols-2">
          {data?.announcements.map((a) => (
            <div key={a.id} className="group rounded-xl border border-stone-200 bg-white p-5">
              <div className="flex items-start justify-between gap-3">
                <div className="flex items-center gap-2.5">
                  <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-violet-50 text-violet-600"><Megaphone className="h-4 w-4" /></span>
                  <div>
                    <p className="font-medium">{a.title}</p>
                    <p className="text-xs text-stone-400">{a.audience === "ALL" ? "Everyone" : a.department?.name || "Department"} · {fmtDate(a.publishedAt || a.createdAt)}</p>
                  </div>
                </div>
                <div className="flex items-center gap-1.5">
                  <StatusPill status={a.priority} />
                  {canManage && (
                    <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-300 group-hover:text-rose-500" onClick={() => setDeleteTarget(a)} aria-label={`Delete ${a.title}`}><Trash2 className="h-3.5 w-3.5" /></Button>
                  )}
                </div>
              </div>
              <p className="mt-3 text-sm leading-relaxed text-stone-600">{a.body}</p>
            </div>
          ))}
          {data?.announcements.length === 0 && <div className="lg:col-span-2"><EmptyState title="No announcements" description="Published announcements appear here for everyone in the workspace." icon={<Megaphone className="h-5 w-5" />} /></div>}
        </div>
      )}

      <AnnouncementDialog open={createOpen} onOpenChange={setCreateOpen} onDone={refresh} />
      <ConfirmDialog open={!!deleteTarget} onOpenChange={(v) => !v && setDeleteTarget(null)} title={`Delete "${deleteTarget?.title}"?`} description="The announcement is removed for everyone." confirmLabel="Delete" destructive
        onConfirm={async () => { if (deleteTarget) { try { await mutate(`/api/v1/tenant/announcements/${deleteTarget.id}`, "DELETE"); toast.success("Deleted"); setDeleteTarget(null); refresh() } catch (e) { toast.error(e instanceof Error ? e.message : "Failed") } } }} />
    </div>
  )
}

function AnnouncementDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const { data: deptData } = useApi<{ departments: Array<{ id: string; name: string }> }>("/api/v1/tenant/departments")
  const [form, setForm] = useState({ title: "", body: "", audience: "ALL", departmentId: "", priority: "NORMAL" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      await mutate("/api/v1/tenant/announcements", "POST", { ...form, departmentId: form.departmentId || null, publish: true })
      toast.success("Announcement published")
      onOpenChange(false)
      setForm({ title: "", body: "", audience: "ALL", departmentId: "", priority: "NORMAL" })
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader><DialogTitle>Publish announcement</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1"><Label>Title *</Label><Input value={form.title} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Body *</Label><Textarea rows={4} value={form.body} onChange={(e) => setForm((f) => ({ ...f, body: e.target.value }))} className="border-stone-200" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label>Audience</Label>
              <Select value={form.audience} onValueChange={(v) => setForm((f) => ({ ...f, audience: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="ALL">Everyone</SelectItem><SelectItem value="DEPARTMENT">Department</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label>Priority</Label>
              <Select value={form.priority} onValueChange={(v) => setForm((f) => ({ ...f, priority: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="NORMAL">Normal</SelectItem><SelectItem value="HIGH">High</SelectItem><SelectItem value="URGENT">Urgent</SelectItem></SelectContent>
              </Select>
            </div>
          </div>
          {form.audience === "DEPARTMENT" && (
            <div className="space-y-1">
              <Label>Department</Label>
              <Select value={form.departmentId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, departmentId: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
                <SelectContent>{deptData?.departments.map((d) => <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          )}
          <p className="text-xs text-stone-400">In-app notifications are sent to the audience immediately.</p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.title || !form.body} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Publish</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- Documents ----------------
interface DocRow { id: string; name: string; category: string; fileName: string | null; sizeBytes: number | null; accessLevel: string; issuedOn: string | null; expiresOn: string | null; createdAt: string; employee: { firstName: string; lastName: string; employeeCode: string } | null }

const DOC_CATEGORIES = ["OFFER_LETTER", "CONTRACT", "ID_PROOF", "CERTIFICATE", "POLICY", "OTHER"]
const ACCESS_LEVELS = ["ADMIN_ONLY", "HR", "MANAGER", "SELF"]

export function DocumentsPage({ role }: { role: string }) {
  const canManage = ["OWNER", "HR_ADMIN", "HR_MANAGER"].includes(role)
  const { data, loading, error, refresh } = useApi<{ documents: DocRow[]; employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }>; expiringSoon: Array<{ id: string; name: string; expiresOn: string }> }>("/api/v1/tenant/documents")
  const [uploadOpen, setUploadOpen] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<DocRow | null>(null)

  const columns: Column<DocRow>[] = [
    { key: "name", header: "Document", sortValue: (r) => r.name, render: (r) => (
      <div className="flex items-center gap-2.5">
        <span className="flex h-8 w-8 items-center justify-center rounded-md bg-stone-100 text-stone-500"><FileText className="h-4 w-4" /></span>
        <div><p className="font-medium">{r.name}</p><p className="text-xs text-stone-400">{r.category.replace(/_/g, " ").toLowerCase()}{r.employee ? ` · ${r.employee.firstName} ${r.employee.lastName}` : ""}</p></div>
      </div>
    ) },
    { key: "file", header: "File", hideOnMobile: true, render: (r) => r.fileName ? <span className="text-xs text-stone-500">{(r.sizeBytes / 1024).toFixed(1)} KB</span> : <span className="text-xs text-amber-600">no file</span> },
    { key: "access", header: "Access", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.accessLevel.replace(/_/g, " ").toLowerCase()}</span> },
    { key: "expires", header: "Expires", sortValue: (r) => r.expiresOn || "", render: (r) => r.expiresOn ? <span className={`text-xs ${new Date(r.expiresOn).getTime() - Date.now() < 30 * 86400000 ? "text-rose-600 font-medium" : "text-stone-500"}`}>{fmtDate(r.expiresOn)}</span> : <span className="text-stone-300">—</span> },
    { key: "actions", header: "", render: (r) => (
      <div className="flex justify-end gap-1.5">
        {r.fileName && <Button variant="outline" size="sm" className="h-7 text-xs" onClick={() => window.open(`/api/v1/tenant/documents/${r.id}`, "_blank")}><Download className="mr-1 h-3.5 w-3.5" />Download</Button>}
        {canManage && <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-400 hover:text-rose-600" onClick={() => setDeleteTarget(r)} aria-label={`Delete ${r.name}`}><Trash2 className="h-3.5 w-3.5" /></Button>}
      </div>
    ), className: "text-right" },
  ]

  return (
    <div className="space-y-5">
      <PageHeader title="Documents" description="Secure document vault with role-based access control." breadcrumbs={["Communicate", "Documents"]}
        actions={canManage && <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setUploadOpen(true)}><Upload className="mr-1.5 h-4 w-4" />Add document</Button>} />

      {data && data.expiringSoon.length > 0 && (
        <div className="rounded-lg border border-amber-200 bg-amber-50/70 p-4">
          <p className="text-sm font-medium text-amber-900">{data.expiringSoon.length} document(s) expiring within 30 days</p>
          <ul className="mt-1.5 space-y-0.5">
            {data.expiringSoon.map((d) => <li key={d.id} className="text-xs text-amber-700">{d.name} — expires {fmtDate(d.expiresOn)}</li>)}
          </ul>
        </div>
      )}

      <DataTable columns={columns} rows={data?.documents || []} loading={loading} error={error} onRetry={refresh} pageSize={10}
        searchKeys={(r) => `${r.name} ${r.category} ${r.employee?.firstName || ""} ${r.employee?.lastName || ""}`}
        filters={[{ key: "category", label: "category", options: DOC_CATEGORIES.map((c) => ({ value: c, label: c.replace(/_/g, " ").toLowerCase().replace(/^\w/, (x) => x.toUpperCase()) })) }]}
        emptyTitle="No documents" emptyDescription="Upload policies, offer letters and certificates." />

      <UploadDocDialog open={uploadOpen} onOpenChange={setUploadOpen} employees={data?.employees || []} onDone={refresh} />
      <ConfirmDialog open={!!deleteTarget} onOpenChange={(v) => !v && setDeleteTarget(null)} title={`Delete "${deleteTarget?.name}"?`} confirmLabel="Delete" destructive
        onConfirm={async () => { if (deleteTarget) { try { await mutate(`/api/v1/tenant/documents/${deleteTarget.id}`, "DELETE"); toast.success("Deleted"); setDeleteTarget(null); refresh() } catch (e) { toast.error(e instanceof Error ? e.message : "Failed") } } }} />
    </div>
  )
}

function UploadDocDialog({ open, onOpenChange, employees, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string }>; onDone: () => void }) {
  const [form, setForm] = useState({ name: "", category: "POLICY", employeeId: "", accessLevel: "HR", issuedOn: "", expiresOn: "" })
  const [file, setFile] = useState<File | null>(null)
  const [working, setWorking] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  const submit = async () => {
    setWorking(true)
    try {
      const fd = new FormData()
      fd.append("name", form.name)
      fd.append("category", form.category)
      fd.append("accessLevel", form.accessLevel)
      if (form.employeeId) fd.append("employeeId", form.employeeId)
      if (form.issuedOn) fd.append("issuedOn", form.issuedOn)
      if (form.expiresOn) fd.append("expiresOn", form.expiresOn)
      if (file) fd.append("file", file)
      const res = await upload<{ message: string }>("/api/v1/tenant/documents", fd)
      toast.success(res.message)
      onOpenChange(false)
      setForm({ name: "", category: "POLICY", employeeId: "", accessLevel: "HR", issuedOn: "", expiresOn: "" })
      setFile(null)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Upload failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Add document</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1"><Label>Name *</Label><Input value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} className="border-stone-200" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label>Category</Label>
              <Select value={form.category} onValueChange={(v) => setForm((f) => ({ ...f, category: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>{DOC_CATEGORIES.map((c) => <SelectItem key={c} value={c}>{c.replace(/_/g, " ").toLowerCase().replace(/^\w/, (x) => x.toUpperCase())}</SelectItem>)}</SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label>Access level</Label>
              <Select value={form.accessLevel} onValueChange={(v) => setForm((f) => ({ ...f, accessLevel: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>{ACCESS_LEVELS.map((a) => <SelectItem key={a} value={a}>{a.replace(/_/g, " ").toLowerCase().replace(/^\w/, (x) => x.toUpperCase())}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          </div>
          <div className="space-y-1">
            <Label>Link to employee <span className="text-stone-400">(optional)</span></Label>
            <Select value={form.employeeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Organization-level" /></SelectTrigger>
              <SelectContent className="max-h-48">{employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Issued on</Label><Input type="date" value={form.issuedOn} onChange={(e) => setForm((f) => ({ ...f, issuedOn: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Expires on</Label><Input type="date" value={form.expiresOn} onChange={(e) => setForm((f) => ({ ...f, expiresOn: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1">
            <Label>File <span className="text-stone-400">(PDF, image, txt, doc — max 5 MB)</span></Label>
            <input ref={fileRef} type="file" className="hidden" onChange={(e) => setFile(e.target.files?.[0] || null)} />
            <Button variant="outline" className="border-stone-200" onClick={() => fileRef.current?.click()}><Upload className="mr-2 h-4 w-4" />{file ? file.name : "Choose file"}</Button>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.name} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save document</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- Reports ----------------
export function ReportsPage() {
  const [type, setType] = useState("headcount")
  const { data, loading, error } = useApi<Record<string, unknown>>(`/api/v1/tenant/reports?type=${type}`, [type])

  const REPORTS = [
    { key: "headcount", label: "Headcount", icon: Users },
    { key: "attendance", label: "Attendance", icon: CalendarCheck },
    { key: "leave", label: "Leave", icon: FileText },
    { key: "payroll", label: "Payroll", icon: Wallet },
    { key: "attrition", label: "Attrition", icon: TrendingDown },
    { key: "recruitment", label: "Recruitment", icon: UserSearch },
  ]

  return (
    <div className="space-y-5">
      <PageHeader title="Reports & analytics" description="Computed live from your organization's data. CSV exports available per module." breadcrumbs={["Insights", "Reports"]} />
      <Tabs value={type} onValueChange={setType}>
        <TabsList className="h-auto flex-wrap">
          {REPORTS.map((r) => <TabsTrigger key={r.key} value={r.key} className="text-sm"><r.icon className="mr-1.5 h-4 w-4" />{r.label}</TabsTrigger>)}
        </TabsList>
      </Tabs>

      {loading ? <LoadingRows rows={6} /> : error ? <EmptyState title={error} /> : data ? (
        <div className="space-y-4">
          {type === "headcount" && (
            <>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
                <StatCard label="Total employees" value={String(data.total)} />
                <StatCard label="Departments" value={String((data.byDepartment as Array<{ name: string; count: number }>).length)} />
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-4 text-sm font-semibold">Hires — last 12 months</h3>
                <div className="h-56">
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={data.hires as Array<{ month: string; count: number }>} margin={{ top: 4, right: 4, bottom: 0, left: -22 }}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e7e5e4" vertical={false} />
                      <XAxis dataKey="month" tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} />
                      <YAxis tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} allowDecimals={false} />
                      <ChartTooltip contentStyle={{ fontSize: 12, borderRadius: 8, border: "1px solid #e7e5e4" }} />
                      <Bar dataKey="count" name="Hires" fill="#047857" radius={[4, 4, 0, 0]} maxBarSize={22} />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="rounded-lg border border-stone-200 bg-white p-5">
                  <h3 className="mb-3 text-sm font-semibold">By department</h3>
                  <ul className="space-y-1.5 text-sm">
                    {(data.byDepartment as Array<{ name: string; count: number }>).map((d) => (
                      <li key={d.name} className="flex justify-between"><span className="text-stone-600">{d.name}</span><span className="font-medium tabular-nums">{d.count}</span></li>
                    ))}
                  </ul>
                </div>
                <div className="rounded-lg border border-stone-200 bg-white p-5">
                  <h3 className="mb-3 text-sm font-semibold">By employment type</h3>
                  <ul className="space-y-1.5 text-sm">
                    {(data.byType as Array<{ type: string; count: number }>).map((d) => (
                      <li key={d.type} className="flex justify-between"><span className="text-stone-600">{d.type.replace(/_/g, " ").toLowerCase()}</span><span className="font-medium tabular-nums">{d.count}</span></li>
                    ))}
                  </ul>
                </div>
              </div>
            </>
          )}

          {type === "attendance" && (
            <>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-3">
                <StatCard label="Attendance rate (30d)" value={`${data.attendanceRate}%`} tone="positive" />
                <StatCard label="Records" value={String(data.totalRecords)} />
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-4 text-sm font-semibold">Daily attendance — last 14 days</h3>
                <div className="h-56">
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={data.daily as Array<{ date: string; present: number; absent: number }>} margin={{ top: 4, right: 4, bottom: 0, left: -22 }}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e7e5e4" vertical={false} />
                      <XAxis dataKey="date" tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} />
                      <YAxis tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} allowDecimals={false} />
                      <ChartTooltip contentStyle={{ fontSize: 12, borderRadius: 8, border: "1px solid #e7e5e4" }} />
                      <Bar dataKey="present" name="Present" stackId="a" fill="#047857" radius={[0, 0, 0, 0]} maxBarSize={22} />
                      <Bar dataKey="absent" name="Absent" stackId="a" fill="#e11d48" radius={[4, 4, 0, 0]} maxBarSize={22} />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
              </div>
            </>
          )}

          {type === "leave" && (
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-3 text-sm font-semibold">By status</h3>
                <ul className="space-y-1.5 text-sm">
                  {(data.byStatus as Array<{ status: string; count: number }>).map((s) => (
                    <li key={s.status} className="flex items-center justify-between"><StatusPill status={s.status} /><span className="font-medium tabular-nums">{s.count}</span></li>
                  ))}
                </ul>
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-3 text-sm font-semibold">By leave type</h3>
                <ul className="space-y-1.5 text-sm">
                  {(data.byType as Array<{ name: string; count: number }>).map((s) => (
                    <li key={s.name} className="flex justify-between"><span className="text-stone-600">{s.name}</span><span className="font-medium tabular-nums">{s.count}</span></li>
                  ))}
                </ul>
              </div>
            </div>
          )}

          {type === "payroll" && (
            <>
              <StatCard label="Total paid out" value={compactMoney(Number(data.totalPaid))} tone="positive" />
              <DataTable
                columns={[
                  { key: "period", header: "Period", render: (r) => <span className="font-medium">{String(r.period)}</span> },
                  { key: "status", header: "Status", render: (r) => <StatusPill status={String(r.status)} /> },
                  { key: "employees", header: "Employees", render: (r) => <span className="tabular-nums">{String(r.employees)}</span> },
                  { key: "gross", header: "Gross", render: (r) => <span className="tabular-nums">{money(Number(r.gross))}</span> },
                  { key: "ded", header: "Deductions", render: (r) => <span className="tabular-nums text-rose-600">{money(Number(r.deductions))}</span> },
                  { key: "net", header: "Net", render: (r) => <span className="font-medium tabular-nums">{money(Number(r.net))}</span> },
                ] as Column<Record<string, unknown>>[]}
                rows={(data.runs as Array<Record<string, unknown>>) || []} pageSize={12} emptyTitle="No approved runs yet" />
            </>
          )}

          {type === "attrition" && (
            <>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
                <StatCard label="Active employees" value={String(data.activeEmployees)} />
                <StatCard label="Total exits" value={String(data.totalExits)} tone="danger" />
                <StatCard label="Attrition rate" value={`${data.attritionRate}%`} tone="warning" />
                <StatCard label="Avg tenure" value={`${data.avgTenureMonths} mo`} />
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-4 text-sm font-semibold">Exits — last 12 months</h3>
                <div className="h-48">
                  <ResponsiveContainer width="100%" height="100%">
                    <LineChart data={data.exits as Array<{ month: string; count: number }>} margin={{ top: 4, right: 4, bottom: 0, left: -22 }}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e7e5e4" vertical={false} />
                      <XAxis dataKey="month" tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} />
                      <YAxis tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} allowDecimals={false} />
                      <ChartTooltip contentStyle={{ fontSize: 12, borderRadius: 8, border: "1px solid #e7e5e4" }} />
                      <Line type="monotone" dataKey="count" name="Exits" stroke="#e11d48" strokeWidth={2} dot={false} />
                    </LineChart>
                  </ResponsiveContainer>
                </div>
              </div>
            </>
          )}

          {type === "recruitment" && (
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-3 text-sm font-semibold">Pipeline by stage</h3>
                <ul className="space-y-1.5 text-sm">
                  {(data.byStage as Array<{ stage: string; count: number }>).map((s) => (
                    <li key={s.stage} className="flex items-center justify-between"><StatusPill status={s.stage} /><span className="font-medium tabular-nums">{s.count}</span></li>
                  ))}
                </ul>
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-3 text-sm font-semibold">Applications per job</h3>
                <ul className="space-y-1.5 text-sm">
                  {(data.jobs as Array<{ title: string; applications: number }>).map((j) => (
                    <li key={j.title} className="flex justify-between"><span className="truncate text-stone-600">{j.title}</span><span className="font-medium tabular-nums">{j.applications}</span></li>
                  ))}
                </ul>
              </div>
            </div>
          )}
        </div>
      ) : null}
    </div>
  )
}

// ---------------- Notifications page ----------------
export function NotificationsPage() {
  const { data, loading, error, refresh } = useApi<{ notifications: Array<{ id: string; title: string; body: string | null; kind: string; readAt: string | null; createdAt: string }>; unread: number }>("/api/v1/tenant/notifications")
  const markAll = async () => {
    await mutate("/api/v1/tenant/notifications", "PATCH", { all: true })
    refresh()
  }
  return (
    <div className="mx-auto max-w-2xl space-y-5">
      <PageHeader title="Notifications" description="Approvals, alerts and system events for your account." breadcrumbs={["Notifications"]}
        actions={data && data.unread > 0 && <Button variant="outline" size="sm" className="border-stone-200" onClick={markAll}>Mark all read</Button>} />
      {loading ? <LoadingRows rows={6} /> : error ? <EmptyState title={error} /> : (
        <ul className="divide-y divide-stone-100 rounded-lg border border-stone-200 bg-white">
          {data?.notifications.map((n) => (
            <li key={n.id} className={`flex items-start gap-3 px-5 py-3.5 ${!n.readAt ? "bg-emerald-50/40" : ""}`}>
              <span className={`mt-1.5 h-2 w-2 shrink-0 rounded-full ${n.kind === "WARNING" ? "bg-amber-500" : n.kind === "ERROR" ? "bg-rose-500" : n.kind === "SUCCESS" ? "bg-emerald-500" : "bg-stone-300"}`} />
              <div className="min-w-0 flex-1">
                <p className="text-sm font-medium">{n.title}</p>
                {n.body && <p className="mt-0.5 text-sm text-stone-500">{n.body}</p>}
                <p className="mt-1 text-[11px] text-stone-400">{fmtDateTime(n.createdAt)}</p>
              </div>
            </li>
          ))}
          {data?.notifications.length === 0 && <li className="px-5 py-10"><EmptyState title="No notifications" icon={<Bell className="h-5 w-5" />} /></li>}
        </ul>
      )}
    </div>
  )
}

// ---------------- Tenant audit logs ----------------
interface TAuditRow { id: string; actorEmail: string; actorRole: string | null; action: string; entityType: string | null; entityId: string | null; meta: Record<string, unknown> | null; createdAt: string }

export function AuditLogPage() {
  const { data, loading, error, refresh } = useApi<{ total: number; logs: TAuditRow[] }>("/api/v1/tenant/audit-logs?pageSize=50")
  const columns: Column<TAuditRow>[] = [
    { key: "when", header: "When", sortValue: (r) => r.createdAt, render: (r) => <span className="whitespace-nowrap text-xs text-stone-500">{fmtDateTime(r.createdAt)}</span> },
    { key: "actor", header: "Actor", render: (r) => <div><p className="text-sm font-medium">{r.actorEmail}</p><p className="text-xs text-stone-400">{r.actorRole}</p></div> },
    { key: "action", header: "Action", render: (r) => <span className="rounded bg-stone-100 px-1.5 py-0.5 font-mono text-xs text-stone-700">{r.action}</span> },
    { key: "entity", header: "Entity", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.entityType || "—"}</span> },
    { key: "meta", header: "Detail", hideOnMobile: true, render: (r) => r.meta ? <span className="text-xs text-stone-400">{JSON.stringify(r.meta).slice(0, 44)}…</span> : null },
  ]
  return (
    <div className="space-y-5">
      <PageHeader title="Audit logs" description="Workspace activity — who did what, when." breadcrumbs={["Admin", "Audit logs"]} />
      <DataTable columns={columns} rows={data?.logs || []} loading={loading} error={error} onRetry={refresh}
        searchKeys={(r) => `${r.actorEmail} ${r.action}`} pageSize={15} emptyTitle="No audit events" />
    </div>
  )
}
