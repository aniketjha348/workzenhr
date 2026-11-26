import { z } from "zod"
import { NextResponse } from "next/server"
import { platformDb } from "@/lib/db"
import { route, parseBody, clientIp, fail } from "@/lib/server/api"
import { resolveVirtualHost } from "@/lib/server/auth"
import { checkRateLimit } from "@/lib/server/rate-limit"
import { tenantUrl, appUrl } from "@/lib/server/mailer"
import { issuePasswordResetToken } from "@/lib/server/password-reset"

const schema = z.object({
  email: z.string().email("Enter a valid email address"),
  workspace: z.string().min(1).max(60).optional(),
})

const GENERIC = {
  ok: true,
  message: "If an account exists for that email, we've sent a reset link. It expires in 60 minutes.",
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
    await issuePasswordResetToken({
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
    await issuePasswordResetToken({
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
