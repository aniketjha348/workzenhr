import { z } from "zod"
import { platformDb } from "@/lib/db"
import { ok, ApiError, route, parseBody, fail, clientIp } from "@/lib/server/api"
import { hashPassword } from "@/lib/server/passwords"
import { hashToken } from "@/lib/server/tokens"
import { checkRateLimit } from "@/lib/server/rate-limit"

const schema = z.object({
  token: z.string().min(20),
  newPassword: z
    .string()
    .min(8, "Password must be at least 8 characters")
    .max(128, "Password is too long")
    .refine((value) => /[A-Za-z]/.test(value) && /[0-9]/.test(value), "Use at least one letter and one number"),
})

export const POST = route(async (req) => {
  const ip = clientIp(req)
  const limit = await checkRateLimit(`invite:${ip}`, 10, 300)
  if (!limit.success) return fail(429, "Too many invitation attempts. Please try again later.", "RATE_LIMITED")

  const body = await parseBody(req, schema)
  const tokenHash = hashToken(body.token)
  const user = await platformDb.tenantUser.findFirst({
    where: { inviteTokenHash: tokenHash, inviteTokenExpiresAt: { gt: new Date() }, status: "INVITED" },
    include: { tenant: { select: { slug: true, status: true } } },
  })
  if (!user || !user.tenant) throw new ApiError(400, "Invitation is invalid or expired.", "INVITE_INVALID")
  if (user.tenant.status !== "ACTIVE" && user.tenant.status !== "TRIALING") {
    throw new ApiError(403, "This workspace is not active. Contact your administrator.", "WORKSPACE_INACTIVE")
  }

  await platformDb.$transaction(async (tx) => {
    const result = await tx.tenantUser.updateMany({
      where: { id: user.id, inviteTokenHash: tokenHash, inviteTokenExpiresAt: { gt: new Date() }, status: "INVITED" },
      data: {
        passwordHash: hashPassword(body.newPassword), status: "ACTIVE", inviteTokenHash: null,
        inviteTokenExpiresAt: null, mustChangePassword: false,
      },
    })
    if (result.count !== 1) throw new ApiError(400, "Invitation is invalid or expired.", "INVITE_INVALID")
    await tx.authSession.deleteMany({ where: { tenantUserId: user.id } })
    await tx.tenantAuditLog.create({
      data: { tenantId: user.tenantId, actorEmail: user.email, actorRole: user.role, action: "auth.invite_accepted", entityType: "TenantUser", entityId: user.id },
    })
  })

  return ok({ ok: true, slug: user.tenant.slug, message: "Password set. You can now sign in." })
})
