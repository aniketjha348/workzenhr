import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { hashPassword, verifyPassword } from "@/lib/server/passwords"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "team:manage")
  const tid = ctx.tenant.id
  const users = await db.tenantUser.findMany({
    where: { tenantId: tid },
    orderBy: { createdAt: "asc" },
  })
  const employeeIds = users.map((u) => u.employeeId).filter((id): id is string => !!id)
  const linkedEmployees = employeeIds.length
    ? await db.employee.findMany({
        where: { tenantId: tid, id: { in: employeeIds } },
        select: { id: true, firstName: true, lastName: true, employeeCode: true },
      })
    : []
  const employeeById = new Map(linkedEmployees.map((e) => [e.id, e]))
  return ok({
    users: users.map((u) => ({
      id: u.id, email: u.email, name: u.name, role: u.role, status: u.status, employeeId: u.employeeId,
      employee: u.employeeId ? employeeById.get(u.employeeId) ?? null : null,
      lastLoginAt: u.lastLoginAt, invitedAt: u.invitedAt, createdAt: u.createdAt, hasTempPassword: !!u.tempPassword,
    })),
    currentUserId: ctx.user.id,
  })
})

// invite a workspace user (creates account with a temp password; "email" simulated)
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
    const emp = await db.employee.findFirst({ where: { id: body.employeeId, tenantId: tid, deletedAt: null } })
    if (!emp) throw new ApiError(422, "Invalid employee link")
    if (emp.email && emp.email.toLowerCase() !== email) throw new ApiError(422, `Employee email is ${emp.email} — invite must match`)
  }

  const tempPassword = `Wl-${Math.random().toString(36).slice(2, 10)}${Math.floor(Math.random() * 90 + 10)}`
  const user = await db.tenantUser.create({
    data: {
      tenantId: tid, email, name: body.name, role: body.role,
      status: "INVITED", passwordHash: hashPassword(tempPassword), tempPassword,
      employeeId: body.employeeId || null, invitedAt: new Date(),
    },
  })
  await auditTenant(tid, ctx.user, "user.invited", { entityType: "TenantUser", entityId: user.id, meta: { email, role: body.role } })
  return ok({
    ok: true, user: { id: user.id, email: user.email, name: user.name, role: user.role, status: user.status },
    // sandbox: no SMTP — the invite "email" is surfaced here for the demo
    inviteMessage: `Invitation email simulated. Share credentials securely: ${email} / ${tempPassword}`,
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
  // Only an Owner may grant the Owner role or touch another Owner's account
  if ((body.role === "OWNER" || target.role === "OWNER") && ctx.user.role !== "OWNER") {
    throw new ApiError(403, "Only the organization Owner can manage Owner accounts", "FORBIDDEN")
  }
  if (target.role === "OWNER" && body.role && body.role !== "OWNER") {
    const owners = await db.tenantUser.count({ where: { tenantId: tid, role: "OWNER", status: "ACTIVE" } })
    if (owners <= 1) throw new ApiError(409, "Your organization must keep at least one active Owner")
  }
  if (target.role === "OWNER" && body.status === "SUSPENDED") throw new ApiError(409, "The organization Owner cannot be suspended")

  let tempPassword: string | null = null
  const data: Record<string, unknown> = {}
  if (body.role) data.role = body.role
  if (body.status) data.status = body.status
  if (body.resetPassword) {
    tempPassword = `Wl-${Math.random().toString(36).slice(2, 10)}${Math.floor(Math.random() * 90 + 10)}`
    data.passwordHash = hashPassword(tempPassword)
    data.tempPassword = tempPassword
    data.status = "ACTIVE"
  }
  await db.tenantUser.update({ where: { id: target.id }, data })
  if (body.status === "SUSPENDED" || body.resetPassword) {
    await db.authSession.deleteMany({ where: { tenantUserId: target.id } })
  }
  await auditTenant(tid, ctx.user, "user.updated", { entityType: "TenantUser", entityId: target.id, meta: { email: target.email, ...body } })
  return ok({
    ok: true,
    message: body.resetPassword ? `Password reset for ${target.email}. Temporary password: ${tempPassword}` : "User updated.",
    ...(tempPassword ? { tempPassword } : {}),
  })
})

// verify-password helper for "change my password" flow (any tenant user)
const pwSchema = z.object({ currentPassword: z.string(), newPassword: z.string().min(8) })

export const PUT = route(async (req) => {
  const ctx = await requireTenant(req)
  const user = await db.tenantUser.findUnique({ where: { id: ctx.user.id } })
  if (!user) throw new ApiError(404, "User not found")
  const body = await parseBody(req, pwSchema)
  if (!verifyPassword(body.currentPassword, user.passwordHash)) throw new ApiError(409, "Current password is incorrect")
  if (body.newPassword === body.currentPassword) throw new ApiError(422, "New password must be different")
  await db.tenantUser.update({ where: { id: user.id }, data: { passwordHash: hashPassword(body.newPassword), tempPassword: null } })
  await auditTenant(ctx.tenant.id, ctx.user, "user.password_changed", { entityType: "TenantUser", entityId: user.id })
  return ok({ ok: true, message: "Password changed." })
})
