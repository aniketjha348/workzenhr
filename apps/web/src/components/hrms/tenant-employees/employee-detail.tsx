"use client"
import { useState } from "react"
import { useApi } from "@/lib/client/api"
import { fmtDate, fmtDateTime, money } from "@/lib/client/format"
import { Button } from "@/components/ui/button"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { EmployeeAvatar, StatusBadge, StatCard, LoadingRows, ErrorState } from "@/components/hrms/primitives"
import { ArrowLeft, CalendarDays, Wallet, Mail, Phone, MapPin } from "lucide-react"
import { EmployeeFormDialog } from "./employee-form-dialog"
import { can } from "@/lib/rbac"
import type { EmployeeRow } from "./types"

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
  // Only org metadata is needed here; the manager field resolves employees
  // through the searchable picker instead of a 500-row snapshot.
  const { data: deptData } = useApi<{ departments: Array<{ id: string; name: string }> }>("/api/v1/tenant/departments")
  const { data: desigData } = useApi<{ designations: Array<{ id: string; title: string }> }>("/api/v1/tenant/designations")

  if (loading) return <LoadingRows rows={8} />
  if (error) return <div className="p-6"><ErrorState message={error} onRetry={refresh} /></div>
  if (!data) return <div className="p-6"><ErrorState message="Employee not found" /></div>

  const e = data.employee
  const canEdit = can(role, "employees:write")
  const canSeeSalary = data.salary != null
  const att30 = data.attStats.reduce((s, a) => s + a.count, 0)
  const present30 = data.attStats.find((a) => a.status === "PRESENT" || a.status === "LATE")?.count || 0

  return (
    <div className="space-y-5">
      <Button variant="ghost" size="sm" onClick={onBack} className="-ml-2 text-muted-foreground hover:text-foreground">
        <ArrowLeft className="mr-1.5 h-4 w-4" aria-hidden />All employees
      </Button>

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
          {canEdit && <div className="flex gap-2">
            <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setEditOpen(true)}>Edit profile</Button>
          </div>}
        </div>
        <div className="mt-5 grid grid-cols-2 gap-x-6 gap-y-3 border-t border-stone-100 pt-4 text-sm sm:grid-cols-4">
          <div><p className="flex items-center gap-1.5 text-xs text-stone-500"><Mail className="h-3.5 w-3.5" />Email</p><p className="mt-0.5 truncate">{e.email || "—"}</p></div>
          <div><p className="flex items-center gap-1.5 text-xs text-stone-500"><Phone className="h-3.5 w-3.5" />Phone</p><p className="mt-0.5">{e.phone || "—"}</p></div>
          <div><p className="flex items-center gap-1.5 text-xs text-stone-500"><MapPin className="h-3.5 w-3.5" />Location</p><p className="mt-0.5">{e.workLocation || "—"}</p></div>
          <div><p className="flex items-center gap-1.5 text-xs text-stone-500"><CalendarDays className="h-3.5 w-3.5" />Joined</p><p className="mt-0.5">{fmtDate(e.joiningDate)}</p></div>
          <div><p className="text-xs text-stone-500">Manager</p><p className="mt-0.5">{data.manager ? `${data.manager.firstName} ${data.manager.lastName}` : "—"}</p></div>
          <div><p className="text-xs text-stone-500">Direct reports</p><p className="mt-0.5">{data.reports.length}</p></div>
          <div><p className="text-xs text-stone-500">DOB</p><p className="mt-0.5">{fmtDate(e.dob)}</p></div>
          <div><p className="text-xs text-stone-500">Emergency contact</p><p className="mt-0.5">{e.emergencyContact?.name ? `${e.emergencyContact.name} (${e.emergencyContact.relation || "—"}) ${e.emergencyContact.phone || ""}` : "—"}</p></div>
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
                {data.balances.length === 0 && <li className="text-sm text-stone-500">No balances</li>}
              </ul>
            </div>
            <div className="rounded-lg border border-stone-200 bg-white p-5">
              <h3 className="mb-3 text-sm font-semibold">Recent requests</h3>
              <ul className="space-y-1.5">
                {data.leaveRequests.map((r) => (
                  <li key={r.id} className="flex items-center justify-between gap-2 text-sm">
                    <span className="truncate">{r.leaveType.code} · {r.days}d · {fmtDate(r.startDate)}</span>
                    <StatusBadge status={r.status} />
                  </li>
                ))}
                {data.leaveRequests.length === 0 && <li className="text-sm text-stone-500">No requests</li>}
              </ul>
            </div>
          </div>
        </TabsContent>

        {canSeeSalary && data.salary && (
          <TabsContent value="salary" className="mt-4">
            <div className="rounded-lg border border-stone-200 bg-white p-5">
              <h3 className="mb-1 flex items-center gap-2 text-sm font-semibold"><Wallet className="h-4 w-4 text-emerald-700" />Current salary structure</h3>
              <p className="mb-4 text-xs text-muted-foreground">Effective from {fmtDate(data.salary.effectiveFrom)} · salary details are restricted by your organization's access policy.</p>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
                <div><p className="text-xs text-stone-500">Gross monthly</p><p className="mt-0.5 text-lg font-semibold tabular-nums">{money(data.salary.grossMonthly)}</p></div>
                <div><p className="text-xs text-stone-500">Basic</p><p className="mt-0.5 text-lg font-semibold tabular-nums">{data.salary.basicPercent}%</p></div>
                <div><p className="text-xs text-stone-500">HRA</p><p className="mt-0.5 text-lg font-semibold tabular-nums">{data.salary.hraPercent}%</p></div>
                <div><p className="text-xs text-stone-500">Payslips</p><p className="mt-0.5 text-lg font-semibold tabular-nums">{data.payslips.length}</p></div>
              </div>
              {data.payslips.length > 0 && (
                <ul className="mt-4 divide-y divide-stone-100 border-t border-stone-100">
                  {data.payslips.map((p) => (
                    <li key={p.id} className="flex items-center justify-between py-2 text-sm">
                      <span>{new Date(p.payrollRun.period + "-01").toLocaleDateString("en-IN", { month: "long", year: "numeric" })}</span>
                      <span className="flex items-center gap-3"><StatusBadge status={p.payrollRun.status} /><span className="font-medium tabular-nums">{money(p.netPay)}</span></span>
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
                  <div className="flex items-center justify-between"><span className="text-sm font-medium">{r.cycle}</span><StatusBadge status={r.status} /></div>
                  <div className="mt-1 flex gap-3 text-xs text-stone-500">
                    {r.overallRating && <span>Overall: {r.overallRating}/5</span>}
                    {r.dueDate && <span>Due {fmtDate(r.dueDate)}</span>}
                  </div>
                </li>
              ))}
              {data.reviews.length === 0 && <li className="text-sm text-stone-500">No reviews yet</li>}
            </ul>
          </div>
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-3 text-sm font-semibold">Goals</h3>
            <ul className="space-y-2.5">
              {data.goals.map((g) => (
                <li key={g.id} className="text-sm">
                  <div className="flex items-center justify-between gap-2"><span className="truncate">{g.title}</span><StatusBadge status={g.status} /></div>
                  <div className="mt-1 h-1.5 rounded-full bg-stone-100" role="progressbar" aria-label={`${g.title} progress`} aria-valuemin={0} aria-valuemax={100} aria-valuenow={g.progress}><div className="h-1.5 rounded-full bg-emerald-600" style={{ width: `${g.progress}%` }} /></div>
                </li>
              ))}
              {data.goals.length === 0 && <li className="text-sm text-stone-500">No goals assigned</li>}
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
                  <div><p className="font-medium">{h.title}</p><p className="text-xs text-stone-500">{fmtDateTime(h.date)}{h.detail ? ` · ${h.detail}` : ""}</p></div>
                </li>
              ))}
              {e.assets.length === 0 && <li className="text-sm text-stone-500">No history entries</li>}
            </ul>
          </div>
        </TabsContent>
      </Tabs>

      {canEdit && <EmployeeFormDialog
        open={editOpen} onOpenChange={setEditOpen} mode="edit"
        initial={{ id: e.id, firstName: e.firstName, lastName: e.lastName, email: e.email || "", phone: e.phone || "", dob: e.dob || "", gender: e.gender || "", departmentId: deptData?.departments.find((d) => d.name === data.department?.name)?.id || "", designationId: desigData?.designations.find((d) => d.title === data.designation?.title)?.id || "", managerId: data.manager?.id || "", joiningDate: e.joiningDate, employmentStatus: e.employmentStatus, employmentType: e.employmentType, workLocation: e.workLocation || "",
          exitDate: e.exitDate || "", pan: e.pan || "", uan: e.uan || "", esiNumber: e.esiNumber || "",
          bankName: e.bankName || "", bankAccountNumber: e.bankAccountNumber || "", bankIfsc: e.bankIfsc || "",
          taxRegime: e.taxRegime || "NEW", ptState: e.ptState || "", shiftId: e.shift?.id || "" }}
        departments={deptData?.departments || []} designations={desigData?.designations || []}
        onDone={refresh}
      />}
    </div>
  )
}
