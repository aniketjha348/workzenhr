// Single source of truth for which roles may do what.
//
// Before this module existed, 26 routes each carried their own literal role
// array. They had drifted: PAYROLL_ADMIN could export payroll but not adjust
// leave balances, DEPT_MANAGER could read workforce detail in some screens and
// not others. Every set below is intentional and named — routes must import
// these instead of writing literal arrays.
import type { Permission } from "@/lib/rbac"
import { can } from "@/lib/rbac"

export const ROLES = [
  "OWNER", "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE",
] as const

export type Role = (typeof ROLES)[number]

const set = (...roles: Role[]): ReadonlySet<string> => new Set<string>(roles)

/** HR/owner roles that see the whole organisation (no employee scope). */
export const HR_ROLES = set("OWNER", "HR_ADMIN", "HR_MANAGER")

/** Roles that manage a subset of employees (their reports / headed departments). */
export const MANAGER_ROLES = set("DEPT_MANAGER", "TEAM_LEAD")

/** Roles with organisation-wide attendance visibility. */
export const ORG_ATTENDANCE_ROLES = set("OWNER", "HR_ADMIN", "HR_MANAGER", "PAYROLL_ADMIN")

/** Roles allowed to run/see payroll internals (runs, rules, structures, exports). */
export const PAYROLL_STAFF_ROLES = set("OWNER", "HR_ADMIN", "PAYROLL_ADMIN", "HR_MANAGER")

/** Roles allowed to see sensitive employee fields (PAN, salary, bank, declarations). */
export const SENSITIVE_EMPLOYEE_ROLES = set("OWNER", "PAYROLL_ADMIN", "HR_ADMIN")

/** Roles allowed to configure leave (types, balances, carry-forward, adjustments). */
export const LEAVE_ADMIN_ROLES = HR_ROLES

/** Roles that may view organisation-wide workforce reports. */
export const ORG_REPORT_ROLES = ORG_ATTENDANCE_ROLES

export function hasAnyRole(role: string, roles: ReadonlySet<string>): boolean {
  return roles.has(role)
}

/** Convenience for routes that gate on a permission and a role set together. */
export function canAny(role: string, permissions: Permission[]): boolean {
  return permissions.some((permission) => can(role, permission))
}

/** Roles that may open the full workforce profile of an employee (not payroll-only). */
export const WORKFORCE_VIEW_ROLES: ReadonlySet<string> = new Set<string>([...HR_ROLES, ...MANAGER_ROLES])

/** Separation of duties: payroll is prepared by payroll staff, approved by the owner. */
export const PAYROLL_APPROVER_ROLES: ReadonlySet<string> = set("OWNER", "HR_ADMIN")

/** Roles allowed to cancel a draft payroll run (destructive: deletes payslips). */
export const PAYROLL_CONTROL_ROLES: ReadonlySet<string> = set("OWNER", "HR_ADMIN", "PAYROLL_ADMIN")

/** Admin-tier tenant accounts (user management, credential resets). */
export const TENANT_ADMIN_ROLES: ReadonlySet<string> = set("OWNER", "HR_ADMIN", "PAYROLL_ADMIN")

/** Owner + HR admin: full access to every employee document. */
export const HR_LEAD_ROLES: ReadonlySet<string> = set("OWNER", "HR_ADMIN")
