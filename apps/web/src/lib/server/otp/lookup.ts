import { platformDb } from "@/lib/db"
import { ADMIN_HOST, tenantHost, type HostKind } from "@/lib/host"
import type { UserLookupResult } from "./helpers"
export type { UserLookupResult }

export async function findUserByIdentifier(
  identifier: string,
  workspace?: string,
  host?: HostKind
): Promise<UserLookupResult | null> {
  const raw = identifier.trim()
  if (!raw) return null

  const isEmail = raw.includes("@")
  const email = raw.toLowerCase()
  const phoneDigits = raw.replace(/\D/g, "")
  const phone10 = phoneDigits.length >= 10 ? phoneDigits.slice(-10) : null

  // 1. Check Platform User only on admin or apex/www surface (never on a tenant subdomain)
  const isAdminSurface = host?.kind === "admin" || workspace === "admin"
  const isTenantSurface = host?.kind === "tenant" || (Boolean(workspace) && workspace !== "admin")
  if (isAdminSurface || (!isTenantSurface && isEmail)) {
    const pu = await platformDb.platformUser.findUnique({ where: { email } })
    if (pu && pu.status === "ACTIVE") {
      return {
        userType: "PLATFORM",
        userId: pu.id,
        userEmail: pu.email,
        userName: pu.name,
        userRole: pu.role,
      }
    }
    if (isAdminSurface) return null
  }

  // 2. Resolve target tenant slug
  const targetSlug =
    host && host.kind === "tenant" ? host.slug : workspace && workspace !== "admin" ? workspace : null

  if (targetSlug) {
    const tenant = await platformDb.tenant.findUnique({ where: { slug: targetSlug } })
    if (!tenant || tenant.status === "SUSPENDED" || tenant.status === "DELETED") {
      return null
    }

    if (isEmail) {
      const candidates = await platformDb.tenantUser.findMany({
        where: { tenantId: tenant.id, email },
      })
      const u = candidates[0]
      if (u && u.status === "ACTIVE") {
        return {
          userType: "TENANT",
          userId: u.id,
          userEmail: u.email,
          userName: u.name,
          userRole: u.role,
          tenantId: tenant.id,
          tenantSlug: tenant.slug,
          tenantName: tenant.name,
          employeeId: u.employeeId,
        }
      }
    } else if (phone10) {
      // Find employee by phone within this tenant (select minimal fields)
      const employees = await platformDb.employee.findMany({
        where: { tenantId: tenant.id, phone: { not: null }, deletedAt: null },
        select: { id: true, email: true, phone: true },
      })
      const matchedEmp = employees.find((e) => e.phone && e.phone.replace(/\D/g, "").endsWith(phone10))

      if (matchedEmp) {
        // Look up TenantUser linked to this employee
        let u = await platformDb.tenantUser.findFirst({
          where: { tenantId: tenant.id, employeeId: matchedEmp.id },
        })
        if (!u && matchedEmp.email) {
          u = await platformDb.tenantUser.findFirst({
            where: { tenantId: tenant.id, email: matchedEmp.email.toLowerCase() },
          })
        }
        if (u && u.status === "ACTIVE") {
          return {
            userType: "TENANT",
            userId: u.id,
            userEmail: u.email,
            userName: u.name,
            userRole: u.role,
            tenantId: tenant.id,
            tenantSlug: tenant.slug,
            tenantName: tenant.name,
            employeeId: u.employeeId,
          }
        }
      }
    }
    return null
  }

  // 3. No tenant context (no workspace slug, no workspace host).
  //
  // This used to fall back to a cross-tenant scan: `tenantUser.findFirst({
  // email, tenant: ACTIVE })` with no ORDER BY, plus a full scan of every
  // tenant's employees matched by the last 10 phone digits. That contradicted
  // password login, which refuses to guess (see loginTenantUser), and with a
  // duplicate email it could bind the OTP to whichever workspace the planner
  // returned first. Callers must name the workspace they are signing in to.
  return null
}
