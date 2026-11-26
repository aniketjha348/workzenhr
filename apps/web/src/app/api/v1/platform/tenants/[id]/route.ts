import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform } from "@/lib/server/api"
import { deleteCache } from "@/lib/server/redis"

const patchSchema = z.object({
  name: z.string().min(2).max(80).optional(),
  ownerName: z.string().min(2).max(80).optional(),
  ownerEmail: z.string().email().optional(),
  customDomain: z.string().max(100).nullable().optional(),
  branding: z.record(z.string(), z.unknown()).optional(),
})

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  await requirePlatform(req)
  const { id } = await params
  const tenant = await db.tenant.findUnique({
    where: { id },
    include: { subscription: { include: { plan: true } } },
  })
  if (!tenant) throw new ApiError(404, "Tenant not found")

  const [users, empCount, docs, auditLogs, payments, platformLogs] = await Promise.all([
    db.tenantUser.findMany({ where: { tenantId: tenant.id }, orderBy: { createdAt: "asc" } }),
    db.employee.count({ where: { tenantId: tenant.id, deletedAt: null } }),
    db.documentFile.count({ where: { tenantId: tenant.id } }),
    db.tenantAuditLog.findMany({ where: { tenantId: tenant.id }, orderBy: { createdAt: "desc" }, take: 10 }),
    db.payment.findMany({ where: { tenantId: tenant.id }, orderBy: { createdAt: "desc" }, take: 6 }),
    db.platformAuditLog.count({ where: { tenantSlug: tenant.slug } }),
  ])
  const attCount = await db.attendanceRecord.count({ where: { tenantId: tenant.id } })

  return ok({
    tenant: {
      ...tenant,
      branding: tenant.branding ? JSON.parse(tenant.branding) : {},
      leadMetadata: tenant.settings ? JSON.parse(tenant.settings) : {},
    },
    subscription: tenant.subscription
      ? { ...tenant.subscription, plan: { ...tenant.subscription.plan, features: JSON.parse(tenant.subscription.plan.features) } }
      : null,
    usage: { employees: empCount, users: users.length, documents: docs, attendanceRecords: attCount, platformEvents: platformLogs },
    users: users.map((u) => ({ id: u.id, email: u.email, name: u.name, role: u.role, status: u.status, lastLoginAt: u.lastLoginAt, createdAt: u.createdAt })),
    auditLogs, payments, platformLogs,
  })
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const existing = await db.tenant.findUnique({ where: { id } })
  if (!existing) throw new ApiError(404, "Tenant not found")

  const tenant = await db.tenant.update({
    where: { id },
    data: {
      ...(body.name ? { name: body.name } : {}),
      ...(body.ownerName ? { ownerName: body.ownerName } : {}),
      ...(body.ownerEmail ? { ownerEmail: body.ownerEmail.toLowerCase() } : {}),
      ...(body.customDomain !== undefined ? { customDomain: body.customDomain } : {}),
      ...(body.branding ? { branding: JSON.stringify(body.branding) } : {}),
    },
  })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "tenant.updated", { entityType: "Tenant", entityId: id, tenantSlug: tenant.slug, meta: body as Record<string, unknown> })
  await deleteCache(`slug_lookup:${tenant.slug.toLowerCase()}`)
  return ok({ ok: true, tenant })
})

// soft delete (recoverable)
export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const { id } = await params
  const tenant = await db.tenant.findUnique({ where: { id } })
  if (!tenant) throw new ApiError(404, "Tenant not found")
  if (tenant.deletedAt) throw new ApiError(409, "Tenant is already deleted")
  await db.tenant.update({ where: { id }, data: { status: "DELETED", deletedAt: new Date() } })
  // lock out tenant sessions
  const users = await db.tenantUser.findMany({ where: { tenantId: id }, select: { id: true } })
  await db.authSession.deleteMany({ where: { tenantUserId: { in: users.map((u) => u.id) } } })
  await deleteCache(`slug_lookup:${tenant.slug.toLowerCase()}`)
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "tenant.deleted", { entityType: "Tenant", entityId: id, tenantSlug: tenant.slug })
  return ok({ ok: true, message: "Tenant deleted (recoverable via restore)" })
})
