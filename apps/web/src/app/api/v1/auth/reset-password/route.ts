import { z } from "zod"
import { NextResponse } from "next/server"
import { createHash } from "crypto"
import { platformDb } from "@/lib/db"
import { route, parseBody, clientIp, fail, auditPlatform, auditTenant } from "@/lib/server/api"
import { checkRateLimit } from "@/lib/server/rate-limit"
import { hashPassword } from "@/lib/server/passwords"

const schema = z.object({
  token: z.string().regex(/^[a-f0-9]{64}$/i, "Invalid reset token"),
  password: z
    .string()
    .min(8, "Password must be at least 8 characters")
    .max(128, "Password is too long")
    .refine((value) => /[A-Za-z]/.test(value) && /[0-9]/.test(value), "Use at least one letter and one number"),
})

export const POST = route(async (req) => {
  const ip = clientIp(req)
  const limit = await checkRateLimit(`pwreset:complete:${ip}`, 10, 900)
  if (!limit.success) return fail(429, `Too many attempts. Try again in ${limit.resetInSeconds}s.`, "RATE_LIMITED")

  const body = await parseBody(req, schema)
  const tokenHash = createHash("sha256").update(body.token).digest("hex")
  const record = await platformDb.passwordResetToken.findUnique({ where: { tokenHash } })
  if (!record || record.usedAt || record.expiresAt < new Date()) {
    return fail(400, "This reset link is invalid or has expired. Request a new one.", "INVALID_RESET_TOKEN")
  }

  const passwordHash = hashPassword(body.password)

  if (record.kind === "PLATFORM" && record.platformUserId) {
    const user = await platformDb.platformUser.findUnique({ where: { id: record.platformUserId } })
    if (!user || user.status !== "ACTIVE") return fail(400, "This account is not available. Contact support.", "INVALID_RESET_TOKEN")
    await platformDb.$transaction([
      platformDb.platformUser.update({ where: { id: user.id }, data: { passwordHash } }),
      platformDb.authSession.deleteMany({ where: { platformUserId: user.id } }),
      platformDb.passwordResetToken.update({ where: { id: record.id }, data: { usedAt: new Date() } }),
    ])
    await auditPlatform({ email: user.email, role: user.role }, "platform.password_reset")
    return NextResponse.json({ ok: true, kind: "PLATFORM", message: "Password updated. Sign in with your new password." })
  }

  if (record.kind === "TENANT" && record.tenantUserId) {
    const user = await platformDb.tenantUser.findUnique({ where: { id: record.tenantUserId }, include: { tenant: true } })
    if (!user || !user.tenant) return fail(400, "This account is not available. Contact your administrator.", "INVALID_RESET_TOKEN")
    if (user.tenant.status === "DELETED") return fail(400, "This workspace no longer exists.", "INVALID_RESET_TOKEN")
    await platformDb.$transaction([
      platformDb.tenantUser.update({
        where: { id: user.id },
        data: {
          passwordHash,
          mustChangePassword: false,
          // Setting a password proves control of the mailbox, so an invited
          // account becomes active; suspensions remain an admin decision.
          ...(user.status === "INVITED" ? { status: "ACTIVE" } : {}),
          inviteTokenHash: null,
          inviteTokenExpiresAt: null,
        },
      }),
      platformDb.authSession.deleteMany({ where: { tenantUserId: user.id } }),
      platformDb.passwordResetToken.update({ where: { id: record.id }, data: { usedAt: new Date() } }),
    ])
    await auditTenant(user.tenantId, { email: user.email, role: user.role }, "auth.password_reset")
    return NextResponse.json({
      ok: true,
      kind: "TENANT",
      slug: user.tenant.slug,
      message: "Password updated. Sign in with your new password.",
    })
  }

  return fail(400, "This reset link is invalid or has expired. Request a new one.", "INVALID_RESET_TOKEN")
})
