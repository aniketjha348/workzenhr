"use client";

// Organization — tab sections (departments, designations, teams, locations,
// org chart) extracted from `OrganizationPage.tsx` (behavior-preserving
// split; dialog-open/delete callbacks are passed in from the page).

import { useMemo, useState } from "react";
import { Building2, LayoutGrid, ListTree, MapPin, Plus, Users } from "lucide-react";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { UserAvatar } from "@/components/shared/UserAvatar";
import type {
  DepartmentDTO, DepartmentTreeNodeDTO, DesignationDTO, GradeDTO, LocationDTO, TeamDTO,
} from "@/modules/employees/types";
import { CardSkeletonGrid, EntityActions, TabActions } from "./organization-bits";
import { OrgChartSection } from "./OrgChartSection";
import { DepartmentTreeView } from "./DepartmentTreeView";
import { CustomFieldsDefsAdmin } from "@/modules/employees/ui/CustomFieldsDefsAdmin";

const designationRowKey = (d: DesignationDTO) => d.id;
const gradeRowKey = (g: GradeDTO) => g.id;

export function OrganizationTabs({
  departments, departmentTree, designations, grades, teams, locations, isLoading, canWrite,
  designationColumns, canOpenProfile, canReadEmployees,
  onAddDepartment, onEditDepartment, onDeleteDepartment,
  onAddDesignation,
  onAddGrade, onEditGrade, onDeleteGrade,
  onAddTeam, onEditTeam, onDeleteTeam,
  onAddLocation, onEditLocation, onDeleteLocation,
}: {
  departments: DepartmentDTO[];
  departmentTree: DepartmentTreeNodeDTO[];
  designations: DesignationDTO[];
  grades: GradeDTO[];
  teams: TeamDTO[];
  locations: LocationDTO[];
  isLoading: boolean;
  canWrite: boolean;
  designationColumns: Column<DesignationDTO>[];
  canOpenProfile: boolean;
  canReadEmployees?: boolean;
  onAddDepartment: () => void;
  onEditDepartment: (department: DepartmentDTO) => void;
  onDeleteDepartment: (department: DepartmentDTO) => void;
  onAddDesignation: () => void;
  onAddGrade: () => void;
  onEditGrade: (grade: GradeDTO) => void;
  onDeleteGrade: (grade: GradeDTO) => void;
  onAddTeam: () => void;
  onEditTeam: (team: TeamDTO) => void;
  onDeleteTeam: (team: TeamDTO) => void;
  onAddLocation: () => void;
  onEditLocation: (location: LocationDTO) => void;
  onDeleteLocation: (location: LocationDTO) => void;
}) {
  const [deptView, setDeptView] = useState<"list" | "tree">("list");

  const gradeColumns = useMemo<Column<GradeDTO>[]>(() => [
    { key: "name", header: "Name", render: (g) => <span className="font-medium">{g.name}</span> },
    { key: "level", header: "Level", render: (g) => (g.level != null ? <Badge variant="outline" className="font-mono text-xs">{g.level}</Badge> : "—") },
    { key: "description", header: "Description", render: (g) => g.description ?? "—" },
    ...(canWrite
      ? [{
          key: "actions",
          header: "",
          className: "w-20",
          render: (g: GradeDTO) => (
            <div className="flex justify-end">
              <EntityActions name={g.name} onEdit={() => onEditGrade(g)} onDelete={() => onDeleteGrade(g)} />
            </div>
          ),
        } as Column<GradeDTO>]
      : []),
  ], [canWrite, onEditGrade, onDeleteGrade]);
  const [tabParam, setTabParam] = useUrlString("tab", "departments");
  const validTabs = useMemo(
    () =>
      canReadEmployees !== false
        ? ["departments", "designations", "grades", "teams", "locations", "custom-fields", "chart"]
        : ["departments", "designations", "grades", "teams", "locations", "chart"],
    [canReadEmployees],
  );
  const activeTab = validTabs.includes(tabParam) ? tabParam : "departments";
  return (
    <Tabs value={activeTab} onValueChange={setTabParam}>
      <TabsList aria-label="Organization sections">
        <TabsTrigger value="departments">Departments</TabsTrigger>
        <TabsTrigger value="designations">Designations</TabsTrigger>
        <TabsTrigger value="grades">Grades</TabsTrigger>
        <TabsTrigger value="teams">Teams</TabsTrigger>
        <TabsTrigger value="locations">Locations</TabsTrigger>
        {canReadEmployees !== false && <TabsTrigger value="custom-fields">Custom fields</TabsTrigger>}
        <TabsTrigger value="chart">Org chart</TabsTrigger>
      </TabsList>

      <TabsContent value="departments" className="mt-4 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="text-sm text-muted-foreground">
            {departments.length} department{departments.length === 1 ? "" : "s"}
          </p>
          <div className="flex items-center gap-2">
            <div className="flex rounded-md border p-0.5" role="group" aria-label="Department view">
              <Button
                size="sm"
                variant={deptView === "list" ? "default" : "ghost"}
                aria-pressed={deptView === "list"}
                onClick={() => setDeptView("list")}
              >
                <LayoutGrid className="mr-1.5 h-3.5 w-3.5" /> List
              </Button>
              <Button
                size="sm"
                variant={deptView === "tree" ? "default" : "ghost"}
                aria-pressed={deptView === "tree"}
                onClick={() => setDeptView("tree")}
              >
                <ListTree className="mr-1.5 h-3.5 w-3.5" /> Tree
              </Button>
            </div>
            {canWrite && (
              <Button size="sm" onClick={onAddDepartment}>
                <Plus className="mr-1.5 h-3.5 w-3.5" /> Add department
              </Button>
            )}
          </div>
        </div>
        {deptView === "tree" && !isLoading ? (
          <DepartmentTreeView
            tree={departmentTree}
            canWrite={canWrite}
            onEditDepartment={onEditDepartment}
            onDeleteDepartment={onDeleteDepartment}
          />
        ) : isLoading ? (
          <CardSkeletonGrid />
        ) : departments.length === 0 ? (
          <EmptyState
            title="No departments yet"
            description="Departments structure your org chart, reports and approvals."
            action={canWrite ? (
              <Button size="sm" onClick={onAddDepartment}>
                <Plus className="mr-1.5 h-3.5 w-3.5" /> Add department
              </Button>
            ) : undefined}
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {departments.map((d) => (
              <Card key={d.id} className="p-0 shadow-xs">
                <CardContent className="space-y-3 p-5">
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-semibold">{d.name}</p>
                      {d.parentName && <p className="mt-0.5 text-xs text-muted-foreground">Under {d.parentName}</p>}
                      {d.location && <p className="mt-0.5 flex items-center gap-1 text-xs text-muted-foreground"><MapPin className="h-3 w-3" />{d.location}</p>}
                    </div>
                    {canWrite && <EntityActions name={d.name} onEdit={() => onEditDepartment(d)} onDelete={() => onDeleteDepartment(d)} />}
                  </div>
                  {d.description && <p className="line-clamp-2 text-xs text-muted-foreground">{d.description}</p>}
                  <div className="flex items-center justify-between border-t pt-3">
                    <div className="flex min-w-0 items-center gap-2">
                      {d.headName ? (
                        <>
                          <UserAvatar name={d.headName} className="h-6 w-6 text-xs" />
                          <span className="truncate text-xs text-muted-foreground">{d.headName}</span>
                        </>
                      ) : (
                        <span className="text-xs text-muted-foreground">No department head</span>
                      )}
                    </div>
                    <span className="flex shrink-0 items-center gap-1 text-xs font-medium">
                      <Users className="h-3.5 w-3.5 text-primary-strong" />
                      {d.employeeCount ?? 0}
                    </span>
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        )}
      </TabsContent>

      <TabsContent value="designations" className="mt-4 space-y-4">
        <TabActions
          title={`${designations.length} designation${designations.length === 1 ? "" : "s"}`}
          canWrite={canWrite}
          addLabel="Add designation"
          onAdd={onAddDesignation}
        />
        <DataTable
          columns={designationColumns}
          rows={designations}
          loading={isLoading}
          rowKey={designationRowKey}
          emptyTitle="No designations yet"
          emptyDescription="Designations define titles and levels across your organization."
          emptyAction={canWrite ? (
            <Button size="sm" onClick={onAddDesignation}>
              <Plus className="mr-1.5 h-3.5 w-3.5" /> Add designation
            </Button>
          ) : undefined}
        />
      </TabsContent>

      <TabsContent value="grades" className="mt-4 space-y-4">
        <TabActions
          title={`${grades.length} grade${grades.length === 1 ? "" : "s"}`}
          canWrite={canWrite}
          addLabel="Add grade"
          onAdd={onAddGrade}
        />
        <DataTable
          columns={gradeColumns}
          rows={grades}
          loading={isLoading}
          rowKey={gradeRowKey}
          emptyTitle="No grades yet"
          emptyDescription="Grades and bands link to designations and define level ordering."
          emptyAction={canWrite ? (
            <Button size="sm" onClick={onAddGrade}>
              <Plus className="mr-1.5 h-3.5 w-3.5" /> Add grade
            </Button>
          ) : undefined}
        />
      </TabsContent>

      <TabsContent value="teams" className="mt-4 space-y-4">
        <TabActions
          title={`${teams.length} team${teams.length === 1 ? "" : "s"}`}
          canWrite={canWrite}
          addLabel="Add team"
          onAdd={onAddTeam}
        />
        {isLoading ? (
          <CardSkeletonGrid />
        ) : teams.length === 0 ? (
          <EmptyState
            title="No teams yet"
            description="Teams group employees within a department under a lead."
            action={canWrite ? (
              <Button size="sm" onClick={onAddTeam}>
                <Plus className="mr-1.5 h-3.5 w-3.5" /> Add team
              </Button>
            ) : undefined}
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {teams.map((t) => (
              <Card key={t.id} className="p-0 shadow-xs">
                <CardContent className="space-y-3 p-5">
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-semibold">{t.name}</p>
                      {t.departmentName && <Badge variant="secondary" className="mt-1 text-xs">{t.departmentName}</Badge>}
                    </div>
                    {canWrite && <EntityActions name={t.name} onEdit={() => onEditTeam(t)} onDelete={() => onDeleteTeam(t)} />}
                  </div>
                  {t.description && <p className="line-clamp-2 text-xs text-muted-foreground">{t.description}</p>}
                  <div className="flex items-center gap-2 border-t pt-3">
                    {t.leadName ? (
                      <>
                        <UserAvatar name={t.leadName} className="h-6 w-6 text-xs" />
                        <span className="truncate text-xs text-muted-foreground">Lead · {t.leadName}</span>
                      </>
                    ) : (
                      <span className="text-xs text-muted-foreground">No team lead appointed</span>
                    )}
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        )}
      </TabsContent>

      <TabsContent value="locations" className="mt-4 space-y-4">
        <TabActions
          title={`${locations.length} location${locations.length === 1 ? "" : "s"}`}
          canWrite={canWrite}
          addLabel="Add location"
          onAdd={onAddLocation}
        />
        {isLoading ? (
          <CardSkeletonGrid />
        ) : locations.length === 0 ? (
          <EmptyState
            title="No locations yet"
            description="Office locations power attendance and org profiles."
            action={canWrite ? (
              <Button size="sm" onClick={onAddLocation}>
                <Plus className="mr-1.5 h-3.5 w-3.5" /> Add location
              </Button>
            ) : undefined}
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {locations.map((l) => (
              <Card key={l.id} className="p-0 shadow-xs">
                <CardContent className="space-y-3 p-5">
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="flex items-center gap-1.5 truncate text-sm font-semibold">
                        <Building2 className="h-4 w-4 shrink-0 text-primary-strong" /> {l.name}
                      </p>
                      {l.city && <p className="mt-0.5 flex items-center gap-1 text-xs text-muted-foreground"><MapPin className="h-3 w-3" />{l.city}</p>}
                    </div>
                    {canWrite && <EntityActions name={l.name} onEdit={() => onEditLocation(l)} onDelete={() => onDeleteLocation(l)} />}
                  </div>
                  {l.address && <p className="text-xs text-muted-foreground">{l.address}</p>}
                  {l.isHQ && (
                    <div className="border-t pt-3">
                      <Badge className="bg-primary/10 text-xs text-primary-strong hover:bg-primary/10">Headquarters</Badge>
                    </div>
                  )}
                </CardContent>
              </Card>
            ))}
          </div>
        )}
      </TabsContent>

      {canReadEmployees !== false && (
        <TabsContent value="custom-fields" className="mt-4">
          <CustomFieldsDefsAdmin />
        </TabsContent>
      )}

      <TabsContent value="chart" className="mt-4">
        <OrgChartSection canOpenProfile={canOpenProfile} />
      </TabsContent>
    </Tabs>
  );
}
