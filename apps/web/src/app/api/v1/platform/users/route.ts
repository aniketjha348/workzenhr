import { passwordSchema } from "@/lib/password-policy"
import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform } from "@/lib/server/api"
import { hashPassword } from "@/lib/server/passwords"
import { PLATFORM_ADMIN_ROLES } from "@/lib/platform-roles"

const createSchema = z.object({
  email: z.string().email(),
  name: z.string().min(2).max(80),
  role: z.enum(["SUPER_ADMIN", "SUPPORT", "FINANCE"]),
  password: passwordSchema,
})

export const GET = route(async (req) => {
  // The staff directory (emails + roles) is super-admin only.
  await requirePlatform(req, PLATFORM_ADMIN_ROLES)
  const users = await db.platformUser.findMany({ orderBy: { createdAt: "asc" } })
  return ok({
    users: users.map((u) => ({ id: u.id, email: u.email, name: u.name, role: u.role, status: u.status, lastLoginAt: u.lastLoginAt, createdAt: u.createdAt })),
  })
})

export const POST = route(async (req) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const body = await parseBody(req, createSchema)
  const email = body.email.toLowerCase()
  const exists = await db.platformUser.findUnique({ where: { email } })
  if (exists) throw new ApiError(409, "A platform user with this email already exists")
  const user = await db.platformUser.create({
    data: { email, name: body.name, role: body.role, passwordHash: hashPassword(body.password), status: "ACTIVE" },
  })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "platform_user.created", { entityType: "PlatformUser", entityId: user.id, meta: { email, role: body.role } })
  return ok({ ok: true, user: { id: user.id, email: user.email, name: user.name, role: user.role, status: user.status } }, 201)
})

const patchSchema = z.object({
  userId: z.string().min(1),
  role: z.enum(["SUPER_ADMIN", "SUPPORT", "FINANCE"]).optional(),
  status: z.enum(["ACTIVE", "SUSPENDED"]).optional(),
})

export const PATCH = route(async (req) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const body = await parseBody(req, patchSchema)
  const target = await db.platformUser.findUnique({ where: { id: body.userId } })
  if (!target) throw new ApiError(404, "Platform user not found")
  if (target.id === admin.user.id && body.status === "SUSPENDED") throw new ApiError(409, "You cannot suspend your own account")
  if (target.role === "SUPER_ADMIN" && body.role && body.role !== "SUPER_ADMIN") {
    const superAdmins = await db.platformUser.count({ where: { role: "SUPER_ADMIN", status: "ACTIVE" } })
    if (superAdmins <= 1) throw new ApiError(409, "At least one active super admin must remain")
  }
  const updated = await db.platformUser.update({
    where: { id: target.id },
    data: { ...(body.role ? { role: body.role } : {}), ...(body.status ? { status: body.status } : {}) },
  })
  if (body.status === "SUSPENDED") await db.authSession.deleteMany({ where: { platformUserId: target.id } })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "platform_user.updated", { entityType: "PlatformUser", entityId: target.id, meta: body as Record<string, unknown> })
  return ok({ ok: true, user: { id: updated.id, email: updated.email, name: updated.name, role: updated.role, status: updated.status } })
})
