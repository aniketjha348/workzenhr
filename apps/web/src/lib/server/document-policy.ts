// ---------------------------------------------------------------------------
// Document vault access policy — ONE predicate shared by list, download,
// PATCH and DELETE so metadata and file access can never diverge.
//
// Levels: ADMIN_ONLY < HR < MANAGER < SELF (visibility), and a document can be
// tied to one employee or to the whole organisation (employeeId = null).
// ---------------------------------------------------------------------------
import type { Prisma } from "@prisma/client"
import type { TenantCtx } from "@/lib/server/auth"
import { HR_LEAD_ROLES, MANAGER_ROLES as MANAGER_ROLES_SHARED } from "@/lib/roles"
import { managedEmployeeIds } from "./authorization"

export type DocumentAccessLevel = "ADMIN_ONLY" | "HR" | "MANAGER" | "SELF"
export interface DocumentPolicyRecord {
  accessLevel: string
  employeeId: string | null
}

const HR_FULL_ROLES = HR_LEAD_ROLES
const MANAGER_ROLES = MANAGER_ROLES_SHARED

/** True when the user may read/download this document. */
export async function canAccessDocument(ctx: TenantCtx, doc: DocumentPolicyRecord): Promise<boolean> {
  const role = ctx.user.role
  const ownEmployeeId = ctx.user.employeeId

  if (HR_FULL_ROLES.has(role)) return true
  // employeeId = null means the document is organisation-wide (e.g. handbook),
  // so every signed-in tenant user may read it.
  if (doc.accessLevel === "SELF" && doc.employeeId === null) return true
  if (role === "HR_MANAGER") {
    if (doc.accessLevel === "ADMIN_ONLY") return false
    if (doc.accessLevel === "SELF") return doc.employeeId === null || doc.employeeId === ownEmployeeId
    if (doc.accessLevel === "MANAGER") {
      return doc.employeeId === null || doc.employeeId === ownEmployeeId || (await managedEmployeeIds(ctx)).includes(doc.employeeId)
    }
    return true // HR level
  }
  if (role === "PAYROLL_ADMIN") {
    // Payroll needs HR records; never other employees' SELF documents.
    return doc.accessLevel === "HR" || (doc.accessLevel === "SELF" && doc.employeeId === ownEmployeeId)
  }
  if (role === "RECRUITER") return doc.accessLevel === "HR"
  if (MANAGER_ROLES.has(role)) {
    if (doc.accessLevel === "SELF") return doc.employeeId === ownEmployeeId
    if (doc.accessLevel === "MANAGER") {
      return doc.employeeId === null || doc.employeeId === ownEmployeeId || (await managedEmployeeIds(ctx)).includes(doc.employeeId)
    }
    return false
  }
  if (role === "EMPLOYEE") {
    return doc.accessLevel === "SELF" && (doc.employeeId === null || doc.employeeId === ownEmployeeId)
  }
  return false
}

type Where = Prisma.DocumentFileWhereInput

/** Prisma `where` fragment that mirrors {@link canAccessDocument}. */
export async function documentVisibilityWhere(ctx: TenantCtx): Promise<Prisma.DocumentFileWhereInput> {
  const role = ctx.user.role
  const own = ctx.user.employeeId
  const tenantId = ctx.tenant.id

  if (HR_FULL_ROLES.has(role)) return { tenantId }
  if (role === "HR_MANAGER") {
    const managed = await managedEmployeeIds(ctx)
    return {
      tenantId,
      accessLevel: { not: "ADMIN_ONLY" },
      OR: [
        { accessLevel: "HR" },
        ...employeeIs([own], (id) => ({ accessLevel: "SELF", ...id })),
        ...employeeIs([own, ...managed], (id) => ({ accessLevel: "MANAGER", ...id })),
      ],
    }
  }

  if (role === "PAYROLL_ADMIN") {
    return {
      tenantId,
      OR: [
        { accessLevel: "HR" },
        ...employeeIs([own], (id) => ({ accessLevel: "SELF", ...id })),
      ],
    }
  }
  if (role === "RECRUITER") {
    return {
      tenantId,
      OR: [{ accessLevel: "HR" }, { accessLevel: "SELF", employeeId: null }],
    }
  }
  if (MANAGER_ROLES.has(role)) {
    const managed = await managedEmployeeIds(ctx)
    return {
      tenantId,
      OR: [
        ...employeeIs([own, ...managed], (id) => ({ accessLevel: "MANAGER", ...id })),
        ...employeeIs([own], (id) => ({ accessLevel: "SELF", ...id })),
      ],
    }
  }
  // EMPLOYEE (and any unknown role): own SELF documents plus org-wide SELF records.
  return {
    tenantId,
    accessLevel: "SELF",
    OR: [{ employeeId: null }, ...(own ? [{ employeeId: own }] : [])],
  }
}

/**
 * Build `employeeId` alternatives for an OR clause: always includes the
 * organisation-wide bucket (employeeId = null) plus each supplied id.
 */
function employeeIs(ids: (string | null | undefined)[], build: (filter: Where) => Where): Where[] {
  const filters: Where[] = [{ employeeId: null }]
  for (const id of new Set(ids.filter((value): value is string => Boolean(value)))) {
    filters.push({ employeeId: id })
  }
  return filters.map(build)
}

/** Only HR admins/owners may create or promote a document to ADMIN_ONLY. */
export function canManageAdminOnlyDocuments(ctx: TenantCtx): boolean {
  return HR_FULL_ROLES.has(ctx.user.role)
}
