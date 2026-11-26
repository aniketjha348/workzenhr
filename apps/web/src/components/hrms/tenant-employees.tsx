"use client"
// Employee management - directory, CRUD, CSV import/export, detail with tabs.
import { useCallback, useEffect, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { api, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, EmployeeAvatar, ConfirmDialog, StatCard, type Column } from "@/components/hrms/primitives"
import { Plus, Download, Upload, Trash2, Users } from "lucide-react"
import { EmployeeFormDialog } from "./tenant-employees/employee-form-dialog"
import { ImportDialog } from "./tenant-employees/import-dialog"
import { STATUSES, type EmployeeRow } from "./tenant-employees/types"
import { useSessionStore } from "@/components/hrms/app-root"
import { can } from "@/lib/rbac"

export { EmployeeFormDialog } from "./tenant-employees/employee-form-dialog"
export { EmployeeDetailPage } from "./tenant-employees/employee-detail"

type EmployeeDirectoryResponse = {
  total: number
  employees: EmployeeRow[]
  departments: Array<{ id: string; name: string }>
  designations: Array<{ id: string; title: string }>
  statusCounts?: Record<string, number>
}

// One page of the roster at a time. Filtering, sorting and the row count are
// resolved by the server so workspaces far above the old 5,000-row aggregation
// ceiling still get every employee.
const DIRECTORY_PAGE_SIZE = 50

// Keep in sync with apps/web/src/app/api/v1/tenant/employees/export/route.ts:
// payroll can read (and export) the directory but cannot mutate it.
const EXPORT_ROLES = ["OWNER", "HR_ADMIN", "HR_MANAGER", "PAYROLL_ADMIN"]

const SORT_OPTIONS = [
  { value: "created:desc", label: "Newest first" },
  { value: "name:asc", label: "Name A–Z" },
  { value: "name:desc", label: "Name Z–A" },
  { value: "code:asc", label: "Employee code" },
  { value: "joined:desc", label: "Recently joined" },
  { value: "status:asc", label: "Status" },
] as const

export function EmployeeListPage({ onOpen }: { onOpen: (id: string) => void }) {
  const role = useSessionStore((state) => state.session?.user?.role) || "EMPLOYEE"
  const canWrite = can(role, "employees:write")
  const canDelete = can(role, "employees:delete")
  const canExport = EXPORT_ROLES.includes(role)
  const [rows, setRows] = useState<EmployeeRow[]>([])
  const [total, setTotal] = useState(0)
  const [statusCounts, setStatusCounts] = useState<Record<string, number>>({})
  const [departments, setDepartments] = useState<Array<{ id: string; name: string }>>([])
  const [designations, setDesignations] = useState<Array<{ id: string; title: string }>>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const [page, setPage] = useState(1)
  // `searchInput` keeps typing responsive; `search` is the debounced value the
  // server actually receives.
  const [searchInput, setSearchInput] = useState("")
  const [search, setSearch] = useState("")
  const [status, setStatus] = useState("ALL")
  const [departmentId, setDepartmentId] = useState("ALL")
  const [sort, setSort] = useState("created")
  const [dir, setDir] = useState<"asc" | "desc">("desc")

  useEffect(() => {
    const timer = setTimeout(() => { setSearch(searchInput.trim()); setPage(1) }, 300)
    return () => clearTimeout(timer)
  }, [searchInput])

  // Reload without rebuilding the query: the effect below owns the fetch, so
  // no effect body calls setState synchronously.
  const [reloadToken, setReloadToken] = useState(0)
  const refresh = useCallback(() => { setReloadToken((token) => token + 1) }, [])

  useEffect(() => {
    let cancelled = false
    const load = async () => {
      try {
        const params = new URLSearchParams({ page: String(page), pageSize: String(DIRECTORY_PAGE_SIZE), sort, dir })
        if (search) params.set("q", search)
        if (status !== "ALL") params.set("employmentStatus", status)
        if (departmentId !== "ALL") params.set("departmentId", departmentId)
        const data = await api<EmployeeDirectoryResponse>(`/api/v1/tenant/employees?${params.toString()}`)
        if (cancelled) return
        setRows(data.employees)
        setTotal(data.total)
        setStatusCounts(data.statusCounts || {})
        setDepartments(data.departments)
        setDesignations(data.designations)
        setError(null)
      } catch (e) {
        if (!cancelled) setError(e instanceof ApiClientError ? e.message : "Failed to load employees")
      } finally {
        if (!cancelled) setLoading(false)
      }
    }
    void load()
    return () => { cancelled = true }
  }, [page, search, status, departmentId, sort, dir, reloadToken])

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
    { key: "actions", header: "", render: (r) => canDelete ? (
      <div className="flex justify-end">
        <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-400 hover:text-rose-600" onClick={(ev) => { ev.stopPropagation(); setDeleteTarget(r) }} aria-label={`Delete ${r.firstName}`}>
          <Trash2 className="h-3.5 w-3.5" />
        </Button>
      </div>
    ) : null, className: "text-right" },
  ]

  return (
    <div className="space-y-5">
      <PageHeader
        title="Employees"
        description="The complete directory of your organization."
        breadcrumbs={["People", "Employees"]}
        actions={(canWrite || canExport) ? (
          <div className="flex flex-wrap gap-2">
            {canWrite && <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setImportOpen(true)}><Upload className="mr-1.5 h-4 w-4" />Import CSV</Button>}
            {canExport && <Button variant="outline" size="sm" className="border-stone-200" onClick={() => window.open("/api/v1/tenant/employees/export", "_blank")}><Download className="mr-1.5 h-4 w-4" />Export</Button>}
            {canWrite && <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Add employee</Button>}
          </div>
        ) : undefined}
      />
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <StatCard label="Total" value={total} icon={<Users className="h-5 w-5" />} />
        <StatCard label="Active" value={statusCounts.ACTIVE ?? "—"} tone="positive" />
        <StatCard label="Probation" value={statusCounts.PROBATION ?? "—"} tone="warning" />
        <StatCard label="Departments" value={departments.length} />
      </div>
      <DataTable
        columns={columns} rows={rows} loading={loading} error={error}         onRetry={() => { setLoading(true); refresh() }} onRowClick={(r) => onOpen(r.id)}
        server={{
          total, page, pageSize: DIRECTORY_PAGE_SIZE,
          search: searchInput,
          onSearchChange: (value) => { setLoading(true); setSearchInput(value); setPage(1) },
          filterValues: { employmentStatus: status, departmentId },
          onFilterChange: (key, value) => {
            setLoading(true)
            if (key === "employmentStatus") setStatus(value)
            else if (key === "departmentId") setDepartmentId(value)
            setPage(1)
          },
          onPageChange: (nextPage) => { setLoading(true); setPage(nextPage) },
        }}
        filters={[
          { key: "employmentStatus", label: "status", options: STATUSES.map((s) => ({ value: s, label: s.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) })) },
          ...(departments.length ? [{ key: "departmentId", label: "department", options: departments.map((d) => ({ value: d.id, label: d.name })) }] : []),
        ]}
        toolbar={
          <Select
            value={`${sort}:${dir}`}
            onValueChange={(value) => {
              setLoading(true)
              const [nextSort, nextDir] = value.split(":")
              setSort(nextSort)
              setDir(nextDir === "asc" ? "asc" : "desc")
              setPage(1)
            }}
          >
            <SelectTrigger className="h-9 w-auto min-w-[150px] border-stone-200" aria-label="Sort employees">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {SORT_OPTIONS.map((option) => <SelectItem key={option.value} value={option.value}>{option.label}</SelectItem>)}
            </SelectContent>
          </Select>
        }
        emptyTitle="No employees yet" emptyDescription="Add your first employee or import a CSV."
        emptyAction={canWrite ? <Button size="sm" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Add employee</Button> : undefined}
      />

      <EmployeeFormDialog open={createOpen} onOpenChange={setCreateOpen} mode="create" departments={departments} designations={designations} onDone={refresh} />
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
