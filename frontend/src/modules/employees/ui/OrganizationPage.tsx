"use client";

// Organization — departments, designations, teams, locations (CRUD, perm
// org:write) and a read-only reporting-line org chart.
import { useCallback, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Pencil, Trash2 } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type {
  DepartmentDTO, DepartmentTreeNodeDTO, DesignationDTO, EmployeeOptionDTO, GradeDTO, LocationDTO, TeamDTO,
} from "@/modules/employees/types";
import { IconAction } from "./organization/organization-bits";
import { buildDepartmentTree } from "./organization/department-tree";
import type { OrgData, OrgKind } from "./organization/organization-types";
import { OrganizationTabs } from "./organization/OrganizationTabs";
import { DepartmentDialog } from "./organization/DepartmentDialog";
import { DesignationDialog } from "./organization/DesignationDialog";
import { GradeDialog } from "./organization/GradeDialog";
import { TeamDialog } from "./organization/TeamDialog";
import { LocationDialog } from "./organization/LocationDialog";
import { DeleteEntityDialog } from "./organization/DeleteEntityDialog";
import { unwrapList } from "./employee-profile-types";

const EMPTY_DESIGNATION_ROWS: DesignationDTO[] = [];

export default function OrganizationPage() {
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "org:write");
  const canListEmployees = hasPerm(permissions, "employees:read");

  const org = useQuery({
    queryKey: ["tenant", "organization"],
    queryFn: () => api.get<OrgData>("/api/v1/tenant/organization"),
  });
  const refetchOrg = org.refetch;
  const handleRetry = useCallback(() => {
    void refetchOrg();
  }, [refetchOrg]);

  // Nested department hierarchy (V15). Falls back to a client-side build
  // from the flat list when the tree endpoint is unavailable.
  const deptTree = useQuery({
    queryKey: ["tenant", "organization", "departments", "tree"],
    queryFn: async () =>
      unwrapList<DepartmentTreeNodeDTO>(await api.get<unknown>("/api/v1/tenant/organization/departments/tree")),
  });

  // Employee picker options for department heads / team leads (cached, shared
  // with the employee form dialog).
  const employees = useQuery({
    queryKey: ["tenant", "employees", "options"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200&status=ACTIVE"),
    enabled: canWrite && canListEmployees,
  });
  const employeeOptions = employees.data?.rows ?? [];

  // Dialog state — one open entity dialog at a time.
  const [deptDialog, setDeptDialog] = useState<{ open: boolean; initial: DepartmentDTO | null }>({ open: false, initial: null });
  const [desigDialog, setDesigDialog] = useState<{ open: boolean; initial: DesignationDTO | null }>({ open: false, initial: null });
  const [gradeDialog, setGradeDialog] = useState<{ open: boolean; initial: GradeDTO | null }>({ open: false, initial: null });
  const [teamDialog, setTeamDialog] = useState<{ open: boolean; initial: TeamDTO | null }>({ open: false, initial: null });
  const [locDialog, setLocDialog] = useState<{ open: boolean; initial: LocationDTO | null }>({ open: false, initial: null });
  const [deleteTarget, setDeleteTarget] = useState<{ kind: OrgKind; id: string; name: string } | null>(null);

  const departments = org.data?.departments ?? [];
  const designations = org.data?.designations ?? EMPTY_DESIGNATION_ROWS;
  const grades = org.data?.grades ?? [];
  const flatDepartments = org.data?.departments;
  const departmentTree = useMemo(
    () => (deptTree.data && deptTree.data.length > 0 ? deptTree.data : buildDepartmentTree(flatDepartments ?? [])),
    [deptTree.data, flatDepartments],
  );

  // Tier C (designations table): the actions column is gated on the
  // `canWrite` permission primitive and captures the stable
  // `setDesigDialog` / `setDeleteTarget` setters.
  const designationColumns = useMemo<Column<DesignationDTO>[]>(
    () => [
      { key: "title", header: "Title", render: (d) => <span className="font-medium">{d.title}</span> },
      { key: "level", header: "Level", render: (d) => (d.level ? <Badge variant="outline" className="font-mono text-xs">{d.level}</Badge> : "—") },
      { key: "grade", header: "Grade", render: (d) => (d.gradeName ? <Badge variant="secondary" className="text-xs">{d.gradeName}</Badge> : "—") },
      { key: "department", header: "Department", render: (d) => d.departmentName ?? "—" },
      { key: "employees", header: "Employees", render: (d) => d.employeeCount ?? 0, className: "text-right" },
      ...(canWrite
        ? [{
            key: "actions",
            header: "",
            className: "w-20",
            render: (d: DesignationDTO) => (
              <div className="flex justify-end gap-1" onClick={(e) => e.stopPropagation()}>
                <IconAction label={`Edit ${d.title}`} onClick={() => setDesigDialog({ open: true, initial: d })}><Pencil className="h-3.5 w-3.5" /></IconAction>
                <IconAction label={`Delete ${d.title}`} destructive onClick={() => setDeleteTarget({ kind: "designations", id: d.id, name: d.title })}><Trash2 className="h-3.5 w-3.5" /></IconAction>
              </div>
            ),
          } as Column<DesignationDTO>]
        : []),
    ],
    [canWrite, setDesigDialog, setDeleteTarget],
  );
  const teams = org.data?.teams ?? [];
  const locations = org.data?.locations ?? [];

  return (
    <>
      <PageHeader
        title="Organization"
        description="Departments, designations, teams, locations and the reporting structure."
      />

      {employees.isError && (
        <p role="alert" className="text-xs text-destructive">
          Couldn&apos;t load employees for the pickers.{" "}
          <button type="button" className="underline" onClick={() => void employees.refetch()}>
            Try again
          </button>
        </p>
      )}

      {org.isError ? (
        <InlineErrorMessage message={org.error.message} onRetry={handleRetry} />
      ) : (
        <OrganizationTabs
          departments={departments}
          departmentTree={departmentTree}
          designations={designations}
          grades={grades}
          teams={teams}
          locations={locations}
          isLoading={org.isLoading}
          canWrite={canWrite}
          designationColumns={designationColumns}
          canOpenProfile={canListEmployees}
          canReadEmployees={canListEmployees}
          onAddDepartment={() => setDeptDialog({ open: true, initial: null })}
          onEditDepartment={(d) => setDeptDialog({ open: true, initial: d })}
          onDeleteDepartment={(d) => setDeleteTarget({ kind: "departments", id: d.id, name: d.name })}
          onAddDesignation={() => setDesigDialog({ open: true, initial: null })}
          onAddGrade={() => setGradeDialog({ open: true, initial: null })}
          onEditGrade={(g) => setGradeDialog({ open: true, initial: g })}
          onDeleteGrade={(g) => setDeleteTarget({ kind: "grades", id: g.id, name: g.name })}
          onAddTeam={() => setTeamDialog({ open: true, initial: null })}
          onEditTeam={(t) => setTeamDialog({ open: true, initial: t })}
          onDeleteTeam={(t) => setDeleteTarget({ kind: "teams", id: t.id, name: t.name })}
          onAddLocation={() => setLocDialog({ open: true, initial: null })}
          onEditLocation={(l) => setLocDialog({ open: true, initial: l })}
          onDeleteLocation={(l) => setDeleteTarget({ kind: "locations", id: l.id, name: l.name })}
        />
      )}

      <DepartmentDialog
        open={deptDialog.open}
        onOpenChange={(o) => setDeptDialog((s) => ({ ...s, open: o }))}
        initial={deptDialog.initial}
        departments={departments}
        tree={deptTree.data}
        employeeOptions={employeeOptions}
        showEmployeePicker={canListEmployees}
      />
      <DesignationDialog
        open={desigDialog.open}
        onOpenChange={(o) => setDesigDialog((s) => ({ ...s, open: o }))}
        initial={desigDialog.initial}
        departments={departments}
        grades={grades}
      />
      <GradeDialog
        open={gradeDialog.open}
        onOpenChange={(o) => setGradeDialog((s) => ({ ...s, open: o }))}
        initial={gradeDialog.initial}
      />
      <TeamDialog
        open={teamDialog.open}
        onOpenChange={(o) => setTeamDialog((s) => ({ ...s, open: o }))}
        initial={teamDialog.initial}
        departments={departments}
        employeeOptions={employeeOptions}
        showEmployeePicker={canListEmployees}
      />
      <LocationDialog
        open={locDialog.open}
        onOpenChange={(o) => setLocDialog((s) => ({ ...s, open: o }))}
        initial={locDialog.initial}
      />

      <DeleteEntityDialog
        target={deleteTarget}
        onClose={() => setDeleteTarget(null)}
      />
    </>
  );
}
