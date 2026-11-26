import { z } from "zod"
import { NextResponse } from "next/server"
import { createHash, randomBytes } from "crypto"
import { platformDb } from "@/lib/db"
import { route, parseBody, clientIp, fail } from "@/lib/server/api"
import { resolveVirtualHost } from "@/lib/server/auth"
import { checkRateLimit } from "@/lib/server/rate-limit"
import { sendTransactionalEmail, emailConfigured, tenantUrl, appUrl } from "@/lib/server/mailer"

const schema = z.object({
  email: z.string().email("Enter a valid email address"),
  workspace: z.string().min(1).max(60).optional(),
})

const TOKEN_TTL_MINUTES = 60
const GENERIC = {
  ok: true,
  message: "If an account exists for that email, we've sent a reset link. It expires in 60 minutes.",
}

function hashToken(raw: string): string {
  return createHash("sha256").update(raw).digest("hex")
}

function resetEmail(link: string, name: string): { text: string; html: string } {
  const text = `Hi ${name},\n\nWe received a request to reset your WorkZenHR password.\n\nReset your password: ${link}\n\nThis link expires in 60 minutes and can be used once. If you did not request this, you can safely ignore this email — your password will not change.`
  return {
    text,
    html: `<div style="font-family:Arial,sans-serif;font-size:14px;line-height:1.6;color:#111827">
      <p>Hi ${name},</p>
      <p>We received a request to reset your WorkZenHR password.</p>
      <p><a href="${link}" style="display:inline-block;background:#0f766e;color:#fff;padding:10px 18px;border-radius:6px;text-decoration:none">Reset your password</a></p>
      <p>Or paste this link into your browser:<br><span style="word-break:break-all;color:#0f766e">${link}</span></p>
      <p style="color:#6b7280">This link expires in 60 minutes and can be used once. If you did not request this, you can safely ignore this email — your password will not change.</p>
    </div>`,
  }
}

async function issueToken(params: {
  kind: "TENANT" | "PLATFORM"
  tenantUserId?: string
  platformUserId?: string
  email: string
  name: string
  link: string
}) {
  const raw = randomBytes(32).toString("hex")
  const expiresAt = new Date(Date.now() + TOKEN_TTL_MINUTES * 60_000)
  await platformDb.passwordResetToken.create({
    data: {
      tokenHash: hashToken(raw),
      kind: params.kind,
      tenantUserId: params.tenantUserId || null,
      platformUserId: params.platformUserId || null,
      expiresAt,
    },
  })
  // Housekeeping: drop this account's stale tokens so a leaked old link dies.
  await platformDb.passwordResetToken.deleteMany({
    where: {
      ...(params.kind === "TENANT" ? { tenantUserId: params.tenantUserId } : { platformUserId: params.platformUserId }),
      OR: [{ usedAt: { not: null } }, { expiresAt: { lt: new Date() } }],
    },
  })
  const link = `${params.link}${raw}`
  const message = resetEmail(link, params.name || "there")
  const result = await sendTransactionalEmail({
    to: params.email,
    subject: "Reset your WorkZenHR password",
    text: message.text,
    html: message.html,
  })
  if (!result.ok) {
    // Never leak the token in the response. Operators can see this in logs.
    console.warn(`[auth] password reset email not delivered to ${params.email}: ${result.error}${emailConfigured() ? "" : " (email transport not configured)"}`)
  }
}

export const POST = route(async (req) => {
  const ip = clientIp(req)
  const ipLimit = await checkRateLimit(`pwreset:ip:${ip}`, 5, 900)
  if (!ipLimit.success) return fail(429, `Too many reset requests. Try again in ${ipLimit.resetInSeconds}s.`, "RATE_LIMITED")

  const body = await parseBody(req, schema)
  const email = body.email.trim().toLowerCase()
  const accountLimit = await checkRateLimit(`pwreset:acct:${email}`, 3, 900)
  if (!accountLimit.success) return NextResponse.json(GENERIC)

  const host = resolveVirtualHost(req)
  const workspace = body.workspace || (host.kind === "tenant" ? host.slug : undefined)

  // Platform administrator account
  const platformUser = await platformDb.platformUser.findUnique({ where: { email } })
  if (platformUser && platformUser.status === "ACTIVE") {
    await issueToken({
      kind: "PLATFORM",
      platformUserId: platformUser.id,
      email: platformUser.email,
      name: platformUser.name,
      link: appUrl("/reset-password?token="),
    })
  }

  // Tenant users. With a workspace we check exactly that tenant; without one we
  // match the address across tenants and send one link per workspace.
  const tenantUsers = workspace
    ? await (async () => {
        const tenant = await platformDb.tenant.findUnique({ where: { slug: workspace } })
        if (!tenant || tenant.status === "SUSPENDED" || tenant.status === "DELETED") return []
        return platformDb.tenantUser.findMany({
          where: { email, tenantId: tenant.id, status: { in: ["ACTIVE", "INVITED", "SUSPENDED"] } },
          include: { tenant: { select: { slug: true, status: true } } },
        })
      })()
    : await platformDb.tenantUser.findMany({
        where: { email, status: { in: ["ACTIVE", "INVITED", "SUSPENDED"] } },
        include: { tenant: { select: { slug: true, status: true } } },
      })

  for (const user of tenantUsers) {
    if (user.tenant.status === "SUSPENDED" || user.tenant.status === "DELETED") continue
    // Suspended users may still reset their password; reactivation stays an admin action.
    await issueToken({
      kind: "TENANT",
      tenantUserId: user.id,
      email: user.email,
      name: user.name,
      link: tenantUrl(user.tenant.slug, "/reset-password?token="),
    })
  }

  // Uniform response — no account enumeration.
  return NextResponse.json(GENERIC)
})
