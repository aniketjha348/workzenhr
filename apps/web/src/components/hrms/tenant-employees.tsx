"use client"
// Employee management - directory, CRUD, CSV import/export, detail with tabs.
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, EmployeeAvatar, ConfirmDialog, StatCard, type Column } from "@/components/hrms/primitives"
import { Plus, Download, Upload, Trash2, Users } from "lucide-react"
import { EmployeeFormDialog } from "./tenant-employees/employee-form-dialog"
import { ImportDialog } from "./tenant-employees/import-dialog"
import { STATUSES, type EmployeeRow } from "./tenant-employees/types"

export { EmployeeFormDialog } from "./tenant-employees/employee-form-dialog"
export { EmployeeDetailPage } from "./tenant-employees/employee-detail"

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
        columns={columns} rows={rows} loading={loading} error={error} onRetry={refresh} onRowClick={(r) => onOpen(r.id)} pageSize={12}
        searchKeys={(r) => `${r.firstName} ${r.lastName} ${r.employeeCode} ${r.email || ""} ${r.department?.name || ""}`}
        filters={[
          { key: "employmentStatus", label: "status", options: STATUSES.map((s) => ({ value: s, label: s.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) })) },
          ...(data ? [{ key: "department", label: "department", options: data.departments.map((d) => ({ value: d.name, label: d.name })), filterValue: (r: EmployeeRow) => r.department?.name || "" }] : []),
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
