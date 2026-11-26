import { TENANT_ADMIN_ROLES } from "@/lib/roles"
import { z } from "zod"
import { db, platformDb } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { hashPassword, verifyPassword } from "@/lib/server/passwords"
import { createInvitation } from "@/lib/server/tokens"
import { generateResetToken, issuePasswordResetToken } from "@/lib/server/password-reset"
import { sendTransactionalEmail, tenantUrl, emailConfigured } from "@/lib/server/mailer"
import { passwordSchema } from "@/lib/password-policy"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "team:manage")
  const tid = ctx.tenant.id
  const users = await db.tenantUser.findMany({ where: { tenantId: tid }, orderBy: { createdAt: "asc" } })
  const employeeIds = users.map((user) => user.employeeId).filter((id): id is string => !!id)
  const linkedEmployees = employeeIds.length
    ? await db.employee.findMany({
        where: { tenantId: tid, id: { in: employeeIds } },
        select: { id: true, firstName: true, lastName: true, employeeCode: true },
      })
    : []
  const employeeById = new Map(linkedEmployees.map((employee) => [employee.id, employee]))
  return ok({
    users: users.map((user) => ({
      id: user.id, email: user.email, name: user.name, role: user.role, status: user.status, employeeId: user.employeeId,
      employee: user.employeeId ? employeeById.get(user.employeeId) ?? null : null,
      lastLoginAt: user.lastLoginAt, invitedAt: user.invitedAt, createdAt: user.createdAt,
      hasPendingInvite: !!user.inviteTokenHash && !!user.inviteTokenExpiresAt && user.inviteTokenExpiresAt > new Date(),
    })),
    currentUserId: ctx.user.id,
  })
})

const createSchema = z.object({
  email: z.string().email(),
  name: z.string().min(2).max(80),
  role: z.enum(["HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE"]),
  employeeId: z.string().optional().nullable(),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "team:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)
  const email = body.email.toLowerCase()
  const exists = await db.tenantUser.findFirst({ where: { tenantId: tid, email } })
  if (exists) throw new ApiError(409, "A user with this email already exists in your workspace")

  if (body.employeeId) {
    const employee = await db.employee.findFirst({ where: { id: body.employeeId, tenantId: tid, deletedAt: null } })
    if (!employee) throw new ApiError(422, "Invalid employee link")
    if (employee.email && employee.email.toLowerCase() !== email) throw new ApiError(422, `Employee email is ${employee.email} — invite must match`)
  }

  const invite = createInvitation()
  const user = await db.tenantUser.create({
    data: {
      tenantId: tid, email, name: body.name, role: body.role,
      status: "INVITED", passwordHash: hashPassword(invite.token),
      inviteTokenHash: invite.tokenHash, inviteTokenExpiresAt: invite.expiresAt,
      mustChangePassword: true, employeeId: body.employeeId || null, invitedAt: new Date(),
    },
  })
  // Email the acceptance link (existing users get the same single-use token as
  // a password-setup link). If no mail transport is configured the raw token is
  // returned so an admin can share the link manually — never silently lost.
  const acceptLink = tenantUrl(ctx.tenant.slug, `/invite/accept?token=${invite.token}`)
  const mail = await sendTransactionalEmail({
    to: email,
    subject: `You're invited to ${ctx.tenant.name} on WorkZenHR`,
    text: `Hi ${body.name},\n\n${ctx.user.name} invited you to join ${ctx.tenant.name} on WorkZenHR as ${body.role.replace(/_/g, " ").toLowerCase()}.\n\nAccept your invitation and set your password: ${acceptLink}\n\nThis link expires in ${Math.round((invite.expiresAt.getTime() - Date.now()) / 86_400_000)} day(s). If you weren't expecting this, ignore this email.`,
  })
  await auditTenant(tid, ctx.user, "user.invited", { entityType: "TenantUser", entityId: user.id, meta: { email, role: body.role, emailSent: mail.ok } })
  return ok({
    ok: true,
    user: { id: user.id, email: user.email, name: user.name, role: user.role, status: user.status },
    // The raw token is a bearer credential — only hand it back when email could
    // not be delivered, so an admin can share the link out-of-band.
    ...(mail.ok ? {} : { inviteToken: invite.token, inviteExpiresAt: invite.expiresAt }),
    emailSent: mail.ok,
    message: mail.ok
      ? `Invitation emailed to ${email}.`
      : `Invitation created, but email delivery is ${emailConfigured() ? "failing" : "not configured"} — share the acceptance link securely.`,
  }, 201)
})

const patchSchema = z.object({
  userId: z.string().min(1),
  role: z.enum(["OWNER", "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE"]).optional(),
  status: z.enum(["ACTIVE", "INVITED", "SUSPENDED"]).optional(),
  resetPassword: z.boolean().optional(),
})

export const PATCH = route(async (req) => {
  const ctx = await requireTenant(req, "team:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, patchSchema)
  const target = await db.tenantUser.findFirst({ where: { id: body.userId, tenantId: tid } })
  if (!target) throw new ApiError(404, "User not found")
  if ((body.role === "OWNER" || target.role === "OWNER") && ctx.user.role !== "OWNER") {
    throw new ApiError(403, "Only the organization Owner can manage Owner accounts", "FORBIDDEN")
  }
  // Resetting an admin-tier account hands over that account: Owner only.
  if (body.resetPassword && TENANT_ADMIN_ROLES.has(target.role) && ctx.user.role !== "OWNER") {
    throw new ApiError(403, "Only the Owner can reset an administrator's password", "FORBIDDEN")
  }
  if (target.role === "OWNER" && body.role && body.role !== "OWNER") {
    const owners = await db.tenantUser.count({ where: { tenantId: tid, role: "OWNER", status: "ACTIVE" } })
    if (owners <= 1) throw new ApiError(409, "Your organization must keep at least one active Owner")
  }
  if (target.role === "OWNER" && body.status === "SUSPENDED") throw new ApiError(409, "The organization Owner cannot be suspended")

  const data: Record<string, unknown> = {}
  let resetIssued: { token: string; delivered: boolean } | undefined
  if (body.role) data.role = body.role
  if (body.status) data.status = body.status
  if (body.resetPassword) {
    // Lock the account: the stored hash becomes unknowable, so the only way in
    // is the emailed single-use token.
    data.passwordHash = hashPassword(generateResetToken())
    data.mustChangePassword = true
    data.status = "INVITED"
  }
  await db.tenantUser.update({ where: { id: target.id }, data })
  if (body.status === "SUSPENDED" || body.resetPassword) {
    await platformDb.authSession.deleteMany({ where: { tenantUserId: target.id } })
  }
  // Same token family as /auth/forgot-password, so the link this emails is
  // actually accepted by /auth/reset-password. Previously this flow minted an
  // invitation token (base64url) that the reset endpoint always rejected.
  if (body.resetPassword) {
    const issued = await issuePasswordResetToken({
      kind: "TENANT",
      tenantUserId: target.id,
      email: target.email,
      name: target.name,
      subject: `Reset your WorkZenHR password for ${ctx.tenant.name}`,
      link: tenantUrl(ctx.tenant.slug, "/reset-password?token="),
    })
    resetIssued = { token: issued.token, delivered: issued.delivered }
  }
  const delivered = resetIssued?.delivered ?? false
  await auditTenant(tid, ctx.user, "user.updated", {
    entityType: "TenantUser",
    entityId: target.id,
    meta: { email: target.email, ...body, emailSent: resetIssued ? delivered : null },
  })
  return ok({
    ok: true,
    message: !body.resetPassword
      ? "User updated."
      : delivered
        ? `Password reset link emailed to ${target.email}.`
        : `Password reset created, but email delivery is ${emailConfigured() ? "failing" : "not configured"} — share the reset link securely.`,
    ...(resetIssued && !delivered ? { resetToken: resetIssued.token } : {}),
    ...(resetIssued ? { emailSent: delivered } : {}),
  })
})

const passwordSchemaChange = z.object({ currentPassword: z.string(), newPassword: passwordSchema })

export const PUT = route(async (req) => {
  const ctx = await requireTenant(req)
  const user = await db.tenantUser.findUnique({ where: { id: ctx.user.id } })
  if (!user) throw new ApiError(404, "User not found")
  const body = await parseBody(req, passwordSchemaChange)
  if (!verifyPassword(body.currentPassword, user.passwordHash)) throw new ApiError(409, "Current password is incorrect")
  if (body.newPassword === body.currentPassword) throw new ApiError(422, "New password must be different")
  await db.tenantUser.update({
    where: { id: user.id },
    data: { passwordHash: hashPassword(body.newPassword), inviteTokenHash: null, inviteTokenExpiresAt: null, mustChangePassword: false },
  })
  await platformDb.authSession.deleteMany({ where: { tenantUserId: user.id } })
  await auditTenant(ctx.tenant.id, ctx.user, "user.password_changed", { entityType: "TenantUser", entityId: user.id })
  return ok({ ok: true, message: "Password changed. Please sign in again." })
})
