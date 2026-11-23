// Shared types and constants for the employee modules.
export const STATUSES = ["ACTIVE", "PROBATION", "NOTICE_PERIOD", "EXITED", "TERMINATED"]
export const TYPES = ["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"]

export interface EmployeeRow {
  id: string; employeeCode: string; firstName: string; lastName: string; email: string | null; phone: string | null
  joiningDate: string; employmentStatus: string; employmentType: string; workLocation: string | null
  department: { name: string } | null; designation: { title: string } | null
  manager: { firstName: string; lastName: string } | null
}

export interface EmpFormData {
  firstName: string; lastName: string; email: string; phone: string; dob: string; gender: string
  departmentId: string; designationId: string; managerId: string; joiningDate: string
  employmentStatus: string; employmentType: string; workLocation: string
}

export const emptyForm: EmpFormData = { firstName: "", lastName: "", email: "", phone: "", dob: "", gender: "", departmentId: "", designationId: "", managerId: "", joiningDate: "", employmentStatus: "ACTIVE", employmentType: "FULL_TIME", workLocation: "" }
