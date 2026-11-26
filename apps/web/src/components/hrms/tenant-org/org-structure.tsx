"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, DataTable, StatusBadge, ConfirmDialog, EmployeeAvatar, LoadingRows, EmptyState, type Column } from "@/components/hrms/primitives"
import { Plus, Trash2, Building2, Clock } from "lucide-react"
import { useSessionStore } from "@/components/hrms/app-root"
import { can } from "@/lib/rbac"
import { ALL_MODULE_KEYS } from "@/lib/plans"
import { renderChartLevel } from "./chart-helpers"
import { SimpleCreateDialog } from "./simple-create-dialog"
import type { DeptRow, DesigRow, ShiftRow, HolidayRow } from "./types"

export function OrgStructurePage() {
  const { session } = useSessionStore()
  const role = session?.user?.role || "EMPLOYEE"
  const canManageOrg = can(role, "org:manage")
  const canManageLeave = can(role, "leave:manage")
  const planModules = session?.plan?.modules ?? ALL_MODULE_KEYS
  const hasShifts = planModules.includes("attendancePro")

  const { data: deptData, refresh: refreshDepts } = useApi<{ departments: DeptRow[] }>("/api/v1/tenant/departments")
  const { data: desigData, refresh: refreshDesigs } = useApi<{ designations: DesigRow[] }>("/api/v1/tenant/designations")
  // Shifts are a plan add-on: requesting them on Starter returns 402, so only
  // ask when the module is actually entitled.
  const { data: shiftData, refresh: refreshShifts } = useApi<{ shifts: ShiftRow[] }>(hasShifts ? "/api/v1/tenant/shifts" : null)
  const { data: holidayData, refresh: refreshHolidays } = useApi<{ holidays: HolidayRow[] }>("/api/v1/tenant/holidays")
  const { data: chartData, loading: chartLoading } = useApi<{ roots: Array<{ id: string; name: string; code: string; title: string; department: string | null; managerId: string | null }>; nodes: Array<{ id: string; name: string; code: string; title: string; department: string | null; managerId: string | null }>; total: number }>("/api/v1/tenant/org-chart")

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
      <PageHeader title="Organization structure" description="Departments, designations, shifts, holidays and the reporting hierarchy." breadcrumbs={["People", "Organization"]} actions={canManageOrg ? <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setDialog({ kind: "dept" })}><Plus className="mr-1.5 h-4 w-4" />Add department</Button> : undefined} />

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
                  {canManageOrg && <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-300 group-hover:text-rose-500" onClick={() => setDeleteTarget({ kind: "dept", id: d.id, name: d.name })} aria-label={`Delete ${d.name}`}><Trash2 className="h-3.5 w-3.5" /></Button>}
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
              { key: "actions", header: "", render: (r) => canManageOrg ? <div className="text-right"><Button variant="ghost" size="icon" className="h-7 w-7 text-stone-400 hover:text-rose-600" onClick={() => setDeleteTarget({ kind: "desig", id: r.id, name: r.title })} aria-label={`Delete ${r.title}`}><Trash2 className="h-3.5 w-3.5" /></Button></div> : null },
            ] as Column<DesigRow>[]}
            rows={desigData?.designations || []} pageSize={10}
            toolbar={canManageOrg ? <Button size="sm" variant="outline" className="border-stone-200" onClick={() => setDialog({ kind: "desig" })}><Plus className="mr-1.5 h-4 w-4" />Designation</Button> : undefined}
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
          {!hasShifts ? (
            <EmptyState
              title="Shifts are an add-on"
              description="Shifts and overtime are included from the Professional plan. Upgrade to configure them."
              icon={<Clock className="h-5 w-5" />}
            />
          ) : (
            <div className="grid gap-4 sm:grid-cols-3">
              {shiftData?.shifts.map((s) => (
                <div key={s.id} className="group rounded-lg border border-stone-200 bg-white p-4">
                  <div className="flex items-start justify-between">
                    <div className="flex items-center gap-2"><Clock className="h-4 w-4 text-emerald-700" /><p className="font-medium">{s.name}</p></div>
                    {canManageOrg && <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-300 group-hover:text-rose-500" onClick={() => setDeleteTarget({ kind: "shift", id: s.id, name: s.name })} aria-label={`Delete ${s.name}`}><Trash2 className="h-3.5 w-3.5" /></Button>}
                  </div>
                  <p className="mt-2 text-sm text-stone-500">{s.startTime} – {s.endTime}</p>
                  <p className="text-xs text-stone-400">{s.breakMinutes} min break · {s.graceMinutes} min grace</p>
                </div>
              ))}
              {canManageOrg && (
                <button onClick={() => setDialog({ kind: "shift" })} className="flex min-h-[120px] flex-col items-center justify-center gap-2 rounded-lg border border-dashed border-stone-300 text-sm text-stone-500 hover:border-emerald-400 hover:text-emerald-700">
                  <Plus className="h-5 w-5" />Add shift
                </button>
              )}
            </div>
          )}
        </TabsContent>

        <TabsContent value="holidays" className="mt-4">
          <DataTable
            columns={[
              { key: "date", header: "Date", sortValue: (r) => r.date, render: (r) => <span className="font-medium">{fmtDate(r.date)}</span> },
              { key: "name", header: "Holiday", render: (r) => r.name },
              { key: "type", header: "Type", render: (r) => <StatusBadge status={r.type === "PUBLIC" ? "ACTIVE" : r.type === "OPTIONAL" ? "DRAFT" : "HIGH"} label={r.type} /> },
              { key: "actions", header: "", render: (r) => canManageLeave ? <div className="text-right"><Button variant="ghost" size="icon" className="h-7 w-7 text-stone-400 hover:text-rose-600" onClick={() => setDeleteTarget({ kind: "holiday", id: r.id, name: r.name })} aria-label={`Delete ${r.name}`}><Trash2 className="h-3.5 w-3.5" /></Button></div> : null },
            ] as Column<HolidayRow>[]}
            rows={holidayData?.holidays || []} pageSize={12}
            toolbar={canManageLeave ? <Button size="sm" variant="outline" className="border-stone-200" onClick={() => setDialog({ kind: "holiday" })}><Plus className="mr-1.5 h-4 w-4" />Holiday</Button> : undefined}
            emptyTitle="No holidays configured"
          />
        </TabsContent>
      </Tabs>

      {/* create dialogs */}
      <SimpleCreateDialog dialog={dialog} onOpenChange={(v) => !v && setDialog(null)}
        onDone={() => { refreshDepts(); refreshDesigs(); refreshShifts(); refreshHolidays() }} />

      <ConfirmDialog open={!!deleteTarget} onOpenChange={(v) => !v && setDeleteTarget(null)} title={`Remove ${deleteTarget?.name}?`} description="This cannot be undone if the record has no dependencies." confirmLabel="Remove" destructive loading={working} onConfirm={doDelete} />
    </div>
  )
}
