// Organization — shared types/constants extracted from `OrganizationPage.tsx`
// (behavior-preserving split).

import type {
  DepartmentDTO, DesignationDTO, GradeDTO, LocationDTO, TeamDTO,
} from "@/modules/employees/types";

export const NONE = "none";

export type OrgKind = "departments" | "designations" | "teams" | "locations" | "grades";

export interface OrgData {
  departments: DepartmentDTO[];
  designations: DesignationDTO[];
  teams: TeamDTO[];
  locations: LocationDTO[];
  /** V15 grades/bands; optional so older payloads without the kind still parse. */
  grades?: GradeDTO[];
}

export interface ChartNode {
  id: string;
  name: string;
  employeeCode: string;
  designationTitle: string | null;
  departmentName: string | null;
  managerId: string | null;
}

export interface OrgChartDTO {
  nodes: ChartNode[];
  departments: { id: string; name: string; headEmployeeId: string | null }[];
}
