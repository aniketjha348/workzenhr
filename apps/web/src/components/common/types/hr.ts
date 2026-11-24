export type EmploymentStatus = "ACTIVE" | "INACTIVE" | "ON_LEAVE" | "EXITED" | "TERMINATED";

export type AttendanceStatus = "PRESENT" | "ABSENT" | "LATE" | "ON_LEAVE" | "HALF_DAY";

export type LeaveStatus = "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";

export type PayrollRunStatus = "DRAFT" | "APPROVED" | "PAID" | "CANCELLED";

export type TenantStatus = "ACTIVE" | "TRIALING" | "SUSPENDED" | "DELETED";

export type PlatformRole = "SUPER_ADMIN" | "SUPPORT" | "FINANCE";

export type TenantRole =
  | "OWNER"
  | "HR_ADMIN"
  | "HR_MANAGER"
  | "DEPT_MANAGER"
  | "TEAM_LEAD"
  | "PAYROLL_ADMIN"
  | "RECRUITER"
  | "EMPLOYEE";
