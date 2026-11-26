import { db } from "@/lib/db"
import type { TenantCtx } from "@/lib/server/auth"
import { HR_ROLES, MANAGER_ROLES, ORG_ATTENDANCE_ROLES } from "@/lib/roles"

/**
 * Employee visibility for a caller: `null` = whole organisation, `[]` = nobody.
 *
 * EXPLICIT CONTRACT: never pass this value directly into a where clause — the
 * `null` case means "no restriction" and would leak every employee. Always use
 * `employeeScopeWhere()` (or its documented equivalent) so the empty/null
 * distinction is handled exactly once.
 */
export async function employeeScope(ctx: TenantCtx, organizationRoles: ReadonlySet<string>): Promise<string[] | null> {
  if (organizationRoles.has(ctx.user.role)) return null
  if (ctx.user.role === "EMPLOYEE") return ctx.user.employeeId ? [ctx.user.employeeId] : []
  if (MANAGER_ROLES.has(ctx.user.role)) return managedEmployeeIds(ctx)
  return []
}

export async function managedEmployeeIds(ctx: TenantCtx): Promise<string[]> {  if (!ctx.user.employeeId) return []
  const [reports, headedDepartments] = await Promise.all([
    db.employee.findMany({ where: { tenantId: ctx.tenant.id, managerId: ctx.user.employeeId, deletedAt: null }, select: { id: true } }),
    db.department.findMany({ where: { tenantId: ctx.tenant.id, headId: ctx.user.employeeId }, select: { id: true } }),
  ])
  const ids = new Set(reports.map((employee) => employee.id))
  if (headedDepartments.length) {
    const departmentEmployees = await db.employee.findMany({
      where: { tenantId: ctx.tenant.id, departmentId: { in: headedDepartments.map((department) => department.id) }, deletedAt: null },
      select: { id: true },
    })
    departmentEmployees.forEach((employee) => ids.add(employee.id))
  }
  return [...ids]
}

export async function canManageEmployee(ctx: TenantCtx, employeeId: string): Promise<boolean> {
  if (HR_ROLES.has(ctx.user.role)) return true
  if (MANAGER_ROLES.has(ctx.user.role)) return (await managedEmployeeIds(ctx)).includes(employeeId)
  return ctx.user.role === "EMPLOYEE" && ctx.user.employeeId === employeeId
}

export async function canApproveLeave(ctx: TenantCtx, employeeId: string): Promise<boolean> {
  if (HR_ROLES.has(ctx.user.role)) return true
  if (MANAGER_ROLES.has(ctx.user.role)) return (await managedEmployeeIds(ctx)).includes(employeeId)
  return false
}

export function canViewSensitiveEmployee(ctx: TenantCtx): boolean {
  return HR_ROLES.has(ctx.user.role) || ctx.user.role === "PAYROLL_ADMIN"
}

export async function currentEmployeeDepartment(ctx: TenantCtx): Promise<string | null> {
  if (!ctx.user.employeeId) return null
  const employee = await db.employee.findFirst({ where: { id: ctx.user.employeeId, tenantId: ctx.tenant.id }, select: { departmentId: true } })
  return employee?.departmentId ?? null
}

export function canViewAnnouncement(
  ctx: TenantCtx,
  announcement: { audience: string; departmentId: string | null; publishedAt: Date | null },
  departmentId: string | null,
): boolean {
  if (HR_ROLES.has(ctx.user.role) || ctx.user.role === "PAYROLL_ADMIN") return true
  if (!announcement.publishedAt) return false
  return announcement.audience === "ALL" || (!!announcement.departmentId && announcement.departmentId === departmentId)
}

export { ORG_ATTENDANCE_ROLES }

/**
 * Turns an employeeScope() result into a where-clause fragment.
 *
 * This is the only sanctioned way to consume a scope, because the null
 * (organisation-wide) case must become "no restriction" exactly once. Passing a
 * raw scope into a query is the bug this helper exists to prevent.
 */
export function employeeScopeWhere(scope: string[] | null, field: "employeeId" | "id" = "employeeId"): Record<string, unknown> {
  return scope ? { [field]: { in: scope } } : {}
}

/** True when the caller may act on this employee, given a resolved scope. */
export function scopeAllows(scope: string[] | null, employeeId: string): boolean {
  return scope === null || scope.includes(employeeId)
}
