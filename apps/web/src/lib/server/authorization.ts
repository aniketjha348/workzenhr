import { db } from "@/lib/db"
import type { TenantCtx } from "@/lib/server/auth"

const HR_ROLES = new Set(["OWNER", "HR_ADMIN", "HR_MANAGER"])
const MANAGER_ROLES = new Set(["DEPT_MANAGER", "TEAM_LEAD"])
const ORG_ATTENDANCE_ROLES = new Set(["OWNER", "HR_ADMIN", "HR_MANAGER", "PAYROLL_ADMIN"])

/** null means organization-wide; an empty array means no accessible employees. */
export async function employeeScope(ctx: TenantCtx, organizationRoles: ReadonlySet<string>): Promise<string[] | null> {
  if (organizationRoles.has(ctx.user.role)) return null
  if (ctx.user.role === "EMPLOYEE") return ctx.user.employeeId ? [ctx.user.employeeId] : []
  if (MANAGER_ROLES.has(ctx.user.role)) return managedEmployeeIds(ctx)
  return []
}

export async function managedEmployeeIds(ctx: TenantCtx): Promise<string[]> {
  if (!ctx.user.employeeId) return []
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
