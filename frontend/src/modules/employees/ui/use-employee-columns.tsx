"use client";

// Employees directory — memoized table columns.
// Split from EmployeesPage.tsx (behavior-preserving).
import { useMemo } from "react";
import { Badge } from "@/components/ui/badge";
import type { Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { fmtDate, inr } from "@/shared/utils/format";
import { Link } from "@/components/layout/router.client";
import type { EmployeeDTO } from "@/modules/employees/types";
import type { StatusAction } from "./EmployeeStatusDialog";
import { RowMenu, SortHeader } from "./EmployeeRowMenu";

export type SortKey = "name" | "code" | "joining";

export function useEmployeeColumns({
  sort, direction, canReadSalary, canWrite, toggleSort,
  handleViewEmployee, handleEditEmployee, handleResetEmployee, handleStatusEmployee,
}: {
  sort: SortKey;
  direction: "asc" | "desc";
  canReadSalary: boolean;
  canWrite: boolean;
  toggleSort: (key: SortKey) => void;
  handleViewEmployee: (e: EmployeeDTO) => void;
  handleEditEmployee: (e: EmployeeDTO) => void;
  handleResetEmployee: (e: EmployeeDTO) => void;
  handleStatusEmployee: (e: EmployeeDTO, action: StatusAction) => void;
}) {
  // Memoized columns: identity only changes when sort/direction/permissions
  // change — not on every keystroke/render. `toggleSort` is included because
  // sortHeader closes over it (its identity only changes with `sort`, already
  // a dep); the page-level handlers are stable ([] deps) so including them
  // never forces a rebuild. Salary/actions pushes stay inside the memo.
  return useMemo<Column<EmployeeDTO>[]>(() => {
    const ariaSortFor = (key: SortKey): "ascending" | "descending" | "none" =>
      sort === key ? (direction === "asc" ? "ascending" : "descending") : "none";

    const sortHeader = (label: string, key: SortKey) => (
      <SortHeader label={label} active={sort === key} dir={direction} ariaSort={ariaSortFor(key)} onClick={() => toggleSort(key)} />
    );

    const cols: Column<EmployeeDTO>[] = [
      {
        key: "employee",
        header: sortHeader("Employee", "name"),
        ariaSort: ariaSortFor("name"),
        mobile: "primary",
        render: (e) => (
          <div className="flex items-center gap-3">
            <UserAvatar name={e.name ?? `${e.firstName} ${e.lastName}`} />
            <div className="min-w-0">
              <Link to={`/app/employees/${e.id}`} className="block truncate text-sm font-medium hover:underline">
                {e.name ?? `${e.firstName} ${e.lastName}`}
              </Link>
              <p className="truncate text-xs text-muted-foreground">{e.email ?? "No email"}</p>
            </div>
          </div>
        ),
      },
      {
        key: "code",
        header: sortHeader("Code", "code"),
        ariaSort: ariaSortFor("code"),
        mobile: "primary",
        render: (e) => (
          <Badge variant="outline" className="font-mono text-xs tracking-wide">{e.employeeCode}</Badge>
        ),
      },
      { key: "department", header: "Department", render: (e) => e.departmentName ?? "—" },
      { key: "designation", header: "Designation", mobile: "Designation", render: (e) => e.designationTitle ?? "—" },
      { key: "manager", header: "Manager", render: (e) => e.managerName ?? "—" },
      { key: "type", header: "Type", mobile: "primary", render: (e) => <StatusBadge value={e.employmentType} className="text-xs" /> },
      { key: "status", header: "Status", mobile: "primary", render: (e) => <StatusBadge value={e.employmentStatus} /> },
      { key: "joined", header: sortHeader("Joined", "joining"), ariaSort: ariaSortFor("joining"), render: (e) => fmtDate(e.joiningDate) },
    ];
    if (canReadSalary) {
      cols.push({
        key: "salary",
        header: "Monthly salary",
        render: (e) => (e.salaryMonthly != null ? inr(e.salaryMonthly) : "—"),
        className: "text-right",
      });
    }
    cols.push({
      key: "actions",
      header: "",
      className: "w-10",
      render: (e) => (
        <div onClick={(ev) => ev.stopPropagation()}>
          <RowMenu
            employee={e}
            canWrite={canWrite}
            onView={() => handleViewEmployee(e)}
            onEdit={() => handleEditEmployee(e)}
            onReset={() => handleResetEmployee(e)}
            onStatus={(action) => handleStatusEmployee(e, action)}
          />
        </div>
      ),
    });
    return cols;
  }, [
    sort,
    direction,
    canReadSalary,
    canWrite,
    toggleSort,
    handleViewEmployee,
    handleEditEmployee,
    handleResetEmployee,
    handleStatusEmployee,
  ]);
}
