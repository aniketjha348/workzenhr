// WorkZen HR — Employees module query keys (single source of truth).
//
// Covers the whole employees surface: directory + detail + profile sections
// + custom fields + organization + the ESS ("My Workspace") cards. Key
// values are byte-identical to the ones the screens used inline before, so
// cross-module invalidations (overview, organization, ess) keep landing.

import type { ProfileSectionSegment } from "@/modules/employees/ui/employee-profile-types";

export interface EmployeeListKeyFilters {
  search: string;
  departmentId: string;
  status: string;
  employmentType: string;
  sort: string;
  direction: string;
  page: number;
}

export const employeeKeys = {
  // Tenant-wide roots used for invalidation
  tenantRoot: () => ["tenant"] as const,
  overview: () => ["tenant", "overview"] as const,
  onboarding: () => ["tenant", "onboarding"] as const,
  documents: () => ["tenant", "documents"] as const,

  // Directory + detail
  employeesRoot: () => ["tenant", "employees"] as const,
  employeesList: (filters: EmployeeListKeyFilters) => ["tenant", "employees", filters] as const,
  employeeRoot: () => ["tenant", "employee"] as const,
  employee: (employeeId: string) => ["tenant", "employee", employeeId] as const,
  employeeHistory: (employeeId: string) =>
    ["tenant", "employee", employeeId, "history"] as const,
  profileSection: (employeeId: string, segment: ProfileSectionSegment) =>
    ["tenant", "employee", employeeId, segment] as const,
  customFieldValues: (employeeId: string) =>
    ["tenant", "employee", employeeId, "custom-fields"] as const,
  customFieldDefs: () => ["tenant", "employees", "custom-fields", "defs"] as const,
  employeeCompleteness: (employeeId: string) =>
    ["tenant", "employee", employeeId, "completeness"] as const,
  profileChangeRequests: (employeeId: string) =>
    ["tenant", "employee", employeeId, "profile-change-requests"] as const,

  // Organization
  organization: () => ["tenant", "organization"] as const,
  organizationTree: () => ["tenant", "organization", "departments", "tree"] as const,
  orgChart: () => ["tenant", "org-chart"] as const,

  // ESS (My Workspace)
  ess: () => ["tenant", "ess"] as const,
  essTeam: () => ["tenant", "ess", "team"] as const,
  essProfileChangeRequests: () => ["tenant", "ess", "profile-change-requests"] as const,
  essFbpAllocationsRoot: () => ["ess", "fbp-allocations"] as const,
  essFbpAllocations: (financialYear: string) => ["ess", "fbp-allocations", financialYear] as const,
  essFbpProofsRoot: () => ["ess", "fbp-proofs"] as const,
  essFbpProofs: (financialYear: string) => ["ess", "fbp-proofs", financialYear] as const,
  essFbpCatalog: () => ["ess", "fbp-catalog"] as const,
  essTaxCertificates: () => ["ess", "tax-certificates"] as const,
  essTaxDeclarationsRoot: () => ["ess", "tax-declarations"] as const,
  essTaxDeclarations: (financialYear: string) => ["ess", "tax-declarations", financialYear] as const,
  essTaxProofsRoot: () => ["ess", "tax-proofs"] as const,
  essTaxProofs: (financialYear: string) => ["ess", "tax-proofs", financialYear] as const,
} as const;
