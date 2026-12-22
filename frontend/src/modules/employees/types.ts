// Employees module DTOs (split from `@/lib/types` per plan §6 — the
// `Organization` + `Employees` sections move here verbatim; `@/lib/types` is
// not edited in this wave and its copies are deleted when the types split
// lands in W23).

export interface DepartmentDTO {
  id: string;
  name: string;
  description: string | null;
  headEmployeeId: string | null;
  headName?: string | null;
  location: string | null;
  employeeCount?: number;
  /** V15 hierarchy: null = top-level department. */
  parentId?: string | null;
  parentName?: string | null;
}

/** Nested department hierarchy node (GET /organization/departments/tree, V15). */
export interface DepartmentTreeNodeDTO {
  id: string;
  name: string;
  description: string | null;
  headEmployeeId: string | null;
  headName: string | null;
  location: string | null;
  employeeCount: number | null;
  parentId: string | null;
  children: DepartmentTreeNodeDTO[];
}

/** Grade / band (organization kind `grades`, V15). */
export interface GradeDTO {
  id: string;
  name: string;
  level: number | null;
  description: string | null;
}

export interface DesignationDTO {
  id: string;
  title: string;
  level: string | null;
  departmentId: string | null;
  departmentName?: string | null;
  employeeCount?: number;
  /** V15 grade link; both null when the designation is ungraded. */
  gradeId?: string | null;
  gradeName?: string | null;
}

export interface TeamDTO {
  id: string;
  name: string;
  description: string | null;
  departmentId: string | null;
  departmentName?: string | null;
  leadEmployeeId: string | null;
  leadName?: string | null;
}

export interface LocationDTO {
  id: string;
  name: string;
  city: string | null;
  address: string | null;
  isHQ: boolean;
}

export interface EmployeeDTO {
  id: string;
  employeeCode: string;
  firstName: string;
  lastName: string;
  name?: string;
  email: string | null;
  phone: string | null;
  dateOfBirth: string | null;
  gender: string | null;
  departmentId: string | null;
  departmentName?: string | null;
  designationId: string | null;
  designationTitle?: string | null;
  managerId: string | null;
  managerName?: string | null;
  employmentType: string;
  employmentStatus: string;
  joiningDate: string;
  exitDate: string | null;
  probationMonths?: number | null;
  confirmedAt?: string | null;
  workLocation: string | null;
  address: string | null;
  city: string | null;
  state: string | null;
  pincode: string | null;
  salaryMonthly?: number | null; // only included with employees:read_salary
  bankName?: string | null;
  bankAccountNumber?: string | null;
  ifscCode?: string | null;
  bankAccountLast4?: string | null;
  panLast4?: string | null;
  pan?: string | null;
  emergencyContactName?: string | null;
  emergencyContactPhone?: string | null;
  uan?: string | null;
  esiNumber?: string | null;
  pfNumber?: string | null;
  epsEligible?: boolean;
  pfExempt?: boolean;
  hasLogin?: boolean;
  avatarUrl?: string | null;
  createdAt: string;
  /** V15: office-location link + rehire lineage (null on non-rehire records). */
  locationId?: string | null;
  previousEmploymentId?: string | null;
}

/** Cheap picker row (GET /employees/options) — deliberately salary-free. */
export interface EmployeeOptionDTO {
  id: string;
  firstName: string;
  lastName: string;
  employeeCode: string;
  employmentStatus: string;
  name: string;
}

// Custom fields (V24, R6) — mirrors backend
// modules/employees/application/{CustomFieldDefDTO,CustomFieldDefCreateRequest,
// CustomFieldDefPatchRequest,CustomFieldValueDTO,CustomFieldValuesRequest}.java.
export type CustomFieldType = "TEXT" | "TEXTAREA" | "NUMBER" | "DATE" | "BOOLEAN" | "SELECT";

export interface CustomFieldDefDTO {
  id: string;
  entityType: string;
  fieldKey: string;
  label: string;
  fieldType: string;
  /** Parsed SELECT options; null for every other field type. */
  options: string[] | null;
  required: boolean;
  sensitive: boolean;
  sortOrder: number | null;
  active: boolean;
  /** V33 presentation grouping label; null/absent = no explicit section ("Details"). */
  section?: string | null;
}

/**
 * One employee custom-field entry (active def joined with current value).
 * `value` is typed by fieldType (string for TEXT/TEXTAREA/SELECT/DATE,
 * number for NUMBER, boolean for BOOLEAN) and null when unset — or when
 * `masked` is true (sensitive value exists but caller lacks
 * employees:read_salary; `hasValue` still reports existence).
 */
export interface CustomFieldValueDTO {
  fieldDefId: string;
  fieldKey: string;
  label: string;
  fieldType: string;
  options: string[] | null;
  required: boolean;
  sensitive: boolean;
  value: string | number | boolean | null;
  masked: boolean;
  hasValue: boolean;
  /** V33 presentation grouping label; null/absent = no explicit section ("Details"). */
  section?: string | null;
}
