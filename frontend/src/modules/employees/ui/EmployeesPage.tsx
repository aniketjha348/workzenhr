"use client";

// Employees directory — searchable, filterable, server-side sorted list with
// import/export, create/edit, lifecycle actions and password resets.
import { useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { Download, Upload, UserPlus, Users } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { DataTable } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { EmployeeFormDialog } from "@/modules/employees/ui/EmployeeFormDialog";
import { EmployeeStatusDialog, type StatusAction } from "@/modules/employees/ui/EmployeeStatusDialog";
import { ResetPasswordDialog } from "@/modules/employees/ui/ResetPasswordDialog";
import { EmployeeImportDialog } from "./EmployeeImportDialog";
import { EmployeesToolbar } from "./EmployeesToolbar";
import { useEmployeeColumns, type SortKey } from "./use-employee-columns";
import { exportEmployeesCsv } from "@/modules/employees/services/employee-api";
import { useEmployeesList, useOrganization } from "@/modules/employees/services/employee-queries";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { EmployeeDTO } from "@/modules/employees/types";

// Stable fallbacks/handlers for DataTable's memoized contract: module-level
// identities never churn between renders (unlike inline `?? []` / arrows).
const EMPTY_ROWS: never[] = [];

function employeeRowKey(e: EmployeeDTO) {
  return e.id;
}

export default function EmployeesPage() {
  const permissions = usePermissions();
  const canRead = hasPerm(permissions, "employees:read");
  const canWrite = hasPerm(permissions, "employees:write");
  const canReadSalary = hasPerm(permissions, "employees:read_salary");
  const canReadOrg = hasPerm(permissions, "org:read");

  // URL-backed list state (URL Batch 2): page/filters/sort derive from
  // route.query during render; defaults are stripped from the URL, so the
  // param-free URL is exactly the pre-conversion one. Free-text search
  // stays LOCAL (PII decision — search text never enters the URL/history).
  const route = useRoute();
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const [departmentId] = useUrlString("departmentId", "ALL");
  const [status] = useUrlString("status", "ALL");
  const [employmentType] = useUrlString("employmentType", "ALL");
  // Sort is enum list state too — narrowed to the API's enum so a garbage
  // seeded value falls back instead of reaching the zod-validated API.
  const [sortParam] = useUrlString("sort", "name");
  const sort: SortKey = sortParam === "code" || sortParam === "joining" ? sortParam : "name";
  const [directionParam] = useUrlString("direction", "asc");
  const direction: "asc" | "desc" = directionParam === "desc" ? "desc" : "asc";

  const [searchInput, setSearchInput] = useState("");
  const [exporting, setExporting] = useState(false);

  // Pattern A (deferred server search): typing updates `searchInput` urgently
  // (input itself), while the settled/deferred value drives the query — so a
  // keystroke doesn't re-render the table/row menus until the deferred value
  // catches up. Page reset: an effect keyed on the settled value writes
  // page=1 with REPLACE. Navigating during render instead would be unsafe —
  // navigate() dispatches popstate synchronously, i.e. a setState on the
  // Router component while THIS component renders (only same-component
  // setState-during-render is sanctioned). The ref guard skips the mount
  // run (a cold-loaded ?page=3 survives) and page-only changes, so the write
  // fires exactly once per settled search change, and Back never steps
  // through search keystrokes (search text is not in the URL at all).
  const deferredSearch = useDeferredValue(searchInput.trim());
  const prevDeferredSearchRef = useRef(deferredSearch);
  useEffect(() => {
    if (prevDeferredSearchRef.current === deferredSearch) return;
    prevDeferredSearchRef.current = deferredSearch;
    setPage(1, { replace: true });
  }, [deferredSearch, setPage]);

  // Multi-key writes (filter + page reset, sort + direction) go through ONE
  // merged navigate: the per-key URL setters each merge into the query
  // snapshot captured at render time, so two setter calls in one handler
  // would let the second overwrite the first. buildQueryString is the
  // helper's own merge (unknown params preserved, defaults stripped here).
  const writeParams = useCallback(
    (patch: Record<string, string | undefined>, opts?: { replace?: boolean }) => {
      navigate(`${route.path}${buildQueryString(route.query, patch)}`, { replace: opts?.replace });
    },
    [route.path, route.query]
  );

  // Dialog state
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<EmployeeDTO | null>(null);
  const [resetting, setResetting] = useState<EmployeeDTO | null>(null);
  const [statusTarget, setStatusTarget] = useState<EmployeeDTO | null>(null);
  const [statusAction, setStatusAction] = useState<StatusAction | null>(null);
  const [importOpen, setImportOpen] = useState(false);

  const actionParam = route.query.action;
  const [prevActionParam, setPrevActionParam] = useState(actionParam);
  if (actionParam !== prevActionParam) {
    setPrevActionParam(actionParam);
    if (actionParam === "new" && canWrite) setEditing(null);
  }
  const effectiveFormOpen = formOpen || (canWrite && actionParam === "new");
  const effectiveEditing = !formOpen && canWrite && actionParam === "new" ? null : editing;
  const effectiveImportOpen = importOpen || (canWrite && actionParam === "import");
  const handleFormOpenChange = useCallback(
    (next: boolean) => {
      setFormOpen(next);
      if (!next) {
        setEditing(null);
        if (actionParam === "new") {
          writeParams({ action: undefined }, { replace: true });
        }
      }
    },
    [actionParam, writeParams],
  );
  const handleImportOpenChange = useCallback(
    (next: boolean) => {
      setImportOpen(next);
      if (!next && actionParam === "import") {
        writeParams({ action: undefined }, { replace: true });
      }
    },
    [actionParam, writeParams],
  );

  const query = useEmployeesList(
    { search: deferredSearch, departmentId, status, employmentType, sort, direction, page },
    { enabled: canRead }
  );
  const org = useOrganization({ enabled: canRead && canReadOrg });

  const employees = useMemo(() => query.data?.rows ?? EMPTY_ROWS, [query.data]);

  const refetchEmployees = query.refetch;
  const handleRetry = useCallback(() => {
    void refetchEmployees();
  }, [refetchEmployees]);

  // Stable RowMenu handlers: take the employee as an argument instead of
  // inline arrows capturing `e` at the callsite. Employee refs are stable
  // via React Query structural sharing, so stale-closure risk is nil.
  const handleViewEmployee = useCallback((e: EmployeeDTO) => navigate(`/app/employees/${e.id}`), []);
  const handleEditEmployee = useCallback((e: EmployeeDTO) => {
    setEditing(e);
    setFormOpen(true);
  }, []);
  const handleResetEmployee = useCallback((e: EmployeeDTO) => setResetting(e), []);
  const handleStatusEmployee = useCallback((e: EmployeeDTO, action: StatusAction) => {
    setStatusTarget(e);
    setStatusAction(action);
  }, []);

  const toggleSort = useCallback(
    (key: SortKey) => {
      if (sort === key) {
        const next = direction === "asc" ? "desc" : "asc";
        writeParams({ direction: next === "asc" ? undefined : next });
      } else {
        writeParams({ sort: key === "name" ? undefined : key, direction: undefined });
      }
    },
    [sort, direction, writeParams]
  );

  const columns = useEmployeeColumns({
    sort,
    direction,
    canReadSalary,
    canWrite,
    toggleSort,
    handleViewEmployee,
    handleEditEmployee,
    handleResetEmployee,
    handleStatusEmployee,
  });

  async function exportCsv() {
    if (exporting) return;
    setExporting(true);
    try {
      const params = new URLSearchParams();
      if (deferredSearch) params.set("search", deferredSearch);
      if (departmentId !== "ALL") params.set("departmentId", departmentId);
      if (status !== "ALL") params.set("status", status);
      if (employmentType !== "ALL") params.set("employmentType", employmentType);
      await exportEmployeesCsv(params);
      toast.success("Export downloaded");
    } catch (err) {
      toast.error((err as Error).message);
    } finally {
      setExporting(false);
    }
  }

  if (!canRead) {
    return (
      <>
        <PageHeader icon={Users} animate title="Employees" description="Your organization's people directory." />
        <RestrictedState what="view the employee directory" />
      </>
    );
  }

  const total = query.data?.total ?? 0;

  return (
    <>
      <PageHeader
        icon={Users}
        title="Employees"
        description={`${total} ${total === 1 ? "person" : "people"} in your workspace.`}
        actions={
          <>
            {canWrite && (
              <Button variant="outline" onClick={() => setImportOpen(true)}>
                <Upload className="mr-1.5 h-4 w-4" /> Import CSV
              </Button>
            )}
            <Button variant="outline" onClick={exportCsv} disabled={exporting} aria-busy={exporting || undefined}>
              <Download className="mr-1.5 h-4 w-4" /> Export CSV
            </Button>
            {canWrite && (
              <Button onClick={() => { setEditing(null); setFormOpen(true); }}>
                <UserPlus className="mr-1.5 h-4 w-4" /> Add employee
              </Button>
            )}
          </>
        }
      />

      <EmployeesToolbar
        searchInput={searchInput}
        onSearchChange={setSearchInput}
        canReadOrg={canReadOrg}
        departmentId={departmentId}
        status={status}
        employmentType={employmentType}
        departments={org.data?.departments ?? []}
        onFilterChange={writeParams}
      />

      {org.isError && (
        <p role="alert" className="text-xs text-destructive">
          Couldn&apos;t load departments.{" "}
          <button type="button" className="underline" onClick={() => void org.refetch()}>
            Try again
          </button>
        </p>
      )}

      {query.isError ? (
        <InlineErrorMessage message={query.error.message} error={query.error} onRetry={handleRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={employees}
          loading={query.isLoading}
          rowKey={employeeRowKey}
          onRowClick={handleViewEmployee}
          page={page}
          total={total}
          pageSize={15}
          onPageChange={setPage}
          emptyTitle="No employees found"
          emptyDescription={
            deferredSearch || departmentId !== "ALL" || status !== "ALL" || employmentType !== "ALL"
              ? "Try clearing the search or filters."
              : "Add your first employee to get started."
          }
          emptyAction={
            deferredSearch || departmentId !== "ALL" || status !== "ALL" || employmentType !== "ALL" ? (
              <Button
                variant="outline"
                onClick={() => {
                  setSearchInput("");
                  writeParams({
                    departmentId: undefined,
                    status: undefined,
                    employmentType: undefined,
                    page: undefined,
                  });
                }}
              >
                Clear filters
              </Button>
            ) : canWrite ? (
              <Button onClick={() => { setEditing(null); setFormOpen(true); }}>
                <UserPlus className="mr-1.5 h-4 w-4" /> Add employee
              </Button>
            ) : undefined
          }
        />
      )}

      <EmployeeFormDialog open={effectiveFormOpen} onOpenChange={handleFormOpenChange} employee={effectiveEditing} />

      <ResetPasswordDialog
        employee={resetting ? { id: resetting.id, name: resetting.name ?? `${resetting.firstName} ${resetting.lastName}` } : null}
        open={Boolean(resetting)}
        onOpenChange={(o) => !o && setResetting(null)}
      />

      <EmployeeStatusDialog
        employee={statusTarget}
        action={statusAction}
        open={Boolean(statusTarget && statusAction)}
        onOpenChange={(o) => { if (!o) { setStatusTarget(null); setStatusAction(null); } }}
      />

      <EmployeeImportDialog open={effectiveImportOpen} onOpenChange={handleImportOpenChange} />
    </>
  );
}
