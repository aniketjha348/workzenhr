import { generateResetToken, issuePasswordResetToken } from "@/lib/server/password-reset"
import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform } from "@/lib/server/api"
import { hashPassword } from "@/lib/server/passwords"
import { createInvitation } from "@/lib/server/tokens"
import { deleteCache } from "@/lib/server/redis"
import { sendTransactionalEmail, emailConfigured, tenantUrl } from "@/lib/server/mailer"

const schema = z.object({
  action: z.enum(["suspend", "activate", "restore", "reset-admin"]),
  userId: z.string().optional(), // for reset-admin
})

export const POST = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const { id } = await params
  const body = await parseBody(req, schema)
  const tenant = await db.tenant.findUnique({ where: { id } })
  if (!tenant) throw new ApiError(404, "Tenant not found")

  if (body.action === "suspend") {
    if (tenant.status === "DELETED") throw new ApiError(409, "Cannot suspend a deleted tenant")
    await db.tenant.update({ where: { id }, data: { status: "SUSPENDED" } })
    // terminate all tenant sessions immediately
    const users = await db.tenantUser.findMany({ where: { tenantId: id }, select: { id: true } })
    await db.authSession.deleteMany({ where: { tenantUserId: { in: users.map((u) => u.id) } } })
    await deleteCache(`slug_lookup:${tenant.slug.toLowerCase()}`)
    await auditPlatform({ email: admin.user.email, role: admin.user.role }, "tenant.suspended", { entityType: "Tenant", entityId: id, tenantSlug: tenant.slug })
    return ok({ ok: true, status: "SUSPENDED", message: "Tenant suspended; all workspace sessions terminated." })
  }

  if (body.action === "activate") {
    if (tenant.status === "DELETED") throw new ApiError(409, "Restore the tenant first before activating")
    await db.tenant.update({ where: { id }, data: { status: "ACTIVE" } })
    await deleteCache(`slug_lookup:${tenant.slug.toLowerCase()}`)
    await auditPlatform({ email: admin.user.email, role: admin.user.role }, "tenant.activated", { entityType: "Tenant", entityId: id, tenantSlug: tenant.slug })
    return ok({ ok: true, status: "ACTIVE", message: "Tenant activated." })
  }

  if (body.action === "restore") {
    if (!tenant.deletedAt) throw new ApiError(409, "Tenant is not deleted")
    await db.tenant.update({ where: { id }, data: { status: "SUSPENDED", deletedAt: null } })
    await deleteCache(`slug_lookup:${tenant.slug.toLowerCase()}`)
    await auditPlatform({ email: admin.user.email, role: admin.user.role }, "tenant.restored", { entityType: "Tenant", entityId: id, tenantSlug: tenant.slug })
    return ok({ ok: true, status: "SUSPENDED", message: "Tenant restored (suspended state) — activate when ready." })
  }

  // reset-admin: rotate the tenant owner/admin password via secure workflow
  if (!body.userId) throw new ApiError(422, "userId is required for reset-admin")
  const target = await db.tenantUser.findFirst({ where: { id: body.userId, tenantId: id } })
  if (!target) throw new ApiError(404, "Tenant user not found")
  await db.tenantUser.update({
    where: { id: target.id },
    data: {
      // Lock the account: only the emailed single-use token opens it again.
      passwordHash: hashPassword(generateResetToken()), mustChangePassword: true, status: "INVITED",
    },
  })
  await db.authSession.deleteMany({ where: { tenantUserId: target.id } })
  // Same token family as /auth/forgot-password, so /auth/reset-password accepts
  // this link — the invitation token it used before was always rejected.
  const issued = await issuePasswordResetToken({
    kind: "TENANT",
    tenantUserId: target.id,
    email: target.email,
    name: target.name,
    subject: `Reset your WorkZenHR password for ${tenant.name}`,
    link: tenantUrl(tenant.slug, "/reset-password?token="),
  })
  const delivered = issued.delivered
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "tenant.admin_access_reset", {
    entityType: "TenantUser", entityId: target.id, tenantSlug: tenant.slug, meta: { email: target.email, emailSent: delivered },
  })
  return ok({
    ok: true,
    message: delivered
      ? `Password reset link emailed to ${target.email}.`
      : `Password reset created, but email delivery is ${emailConfigured() ? "failing" : "not configured"} — share the reset link securely.`,
    ...(delivered ? {} : { resetToken: issued.token }),
    resetExpiresAt: issued.expiresAt,
    emailSent: delivered,
  })
})
