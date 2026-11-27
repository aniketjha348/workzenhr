import { passwordSchema } from "@/lib/password-policy"
import { z } from "zod"
import { NextResponse } from "next/server"
import { provisionTenant, validateSlug } from "@/lib/server/provisioning"
import { route, ok, fail, clientIp, parseBody, auditPlatform } from "@/lib/server/api"
import { SESSION_COOKIE, loginTenantUser } from "@/lib/server/auth"
import { AUTH_SESSION_TTL_SECONDS, AUTH_COOKIE_SECURE, getCookieDomain } from "@/lib/server/env"
import { tenantHost } from "@/lib/host"
import { checkRateLimit } from "@/lib/server/rate-limit"
import { getGlobalSettings } from "@/lib/server/global-settings"
import { sendTransactionalEmail, tenantUrl } from "@/lib/server/mailer"

const schema = z.object({
  orgName: z.string().min(2, "Organization name is required").max(80),
  slug: z.string().min(2, "Workspace subdomain is required").max(30),
  ownerName: z.string().min(2, "Your name is required").max(80),
  email: z.string().email("Enter a valid work email"),
  phone: z.string().min(7, "Enter a valid phone number with country code").max(20).optional(),
  companySize: z.string().optional(),
  industry: z.string().optional(),
  primaryFocus: z.string().optional(),
  password: passwordSchema,
  planCode: z.enum(["STARTER", "PROFESSIONAL", "BUSINESS"]),
})

export const POST = route(async (req) => {
  const ip = clientIp(req)
  // Maintenance mode also pauses self-service signups — they end in a tenant
  // login and provision a new workspace, both of which should be frozen.
  const settings = await getGlobalSettings()
  if (settings.maintenanceMode) {
    return fail(503, "WorkZenHR is under scheduled maintenance. Please try again shortly.", "MAINTENANCE")
  }
  const ipLimit = await checkRateLimit(`signup:ip:${ip}`, 5, 3600)
  if (!ipLimit.success) {
    return fail(
      429,
      `Too many workspaces created from your network. Please wait ${Math.ceil(ipLimit.resetInSeconds / 60)} minutes.`,
      "RATE_LIMITED"
    )
  }

  const body = await parseBody(req, schema)
  const slugError = validateSlug(body.slug)
  if (slugError) return fail(422, slugError, "INVALID_SLUG")

  // Provision the tenant (transactional, idempotent). In production this also
  // queues the verification email; the sandbox simulates "email sent".
  const result = await provisionTenant({
    name: body.orgName,
    slug: body.slug,
    ownerName: body.ownerName,
    ownerEmail: body.email,
    ownerPhone: body.phone,
    companySize: body.companySize,
    industry: body.industry,
    primaryFocus: body.primaryFocus,
    password: body.password,
    planCode: body.planCode,
    trial: false,
  })

  await auditPlatform({ email: body.email, role: "TENANT_OWNER" }, "tenant.self_registered", {
    entityType: "Tenant", entityId: result.tenantId, tenantSlug: result.slug,
    meta: {
      planCode: body.planCode,
      phone: body.phone,
      companySize: body.companySize,
      industry: body.industry,
      primaryFocus: body.primaryFocus,
    },
  })

  // Best-effort welcome email with workspace login URL
  const loginUrl = tenantUrl(result.slug, "/login")
  await sendTransactionalEmail({
    to: body.email,
    subject: `Your WorkZenHR workspace is ready — ${body.orgName}`,
    text: `Hi ${body.ownerName},\n\nYour workspace for ${body.orgName} has been created on the ${body.planCode} plan.\n\nSign in anytime at: ${loginUrl}\nWorkspace subdomain: ${tenantHost(result.slug)}\n\n— WorkZenHR`,
  })

  // auto-login the new owner into their workspace
  const login = await loginTenantUser(body.email, body.password, result.slug, clientIp(req))
  const res = NextResponse.json({
    ok: true,
    slug: result.slug,
    workspaceUrl: tenantHost(result.slug),
    redirect: tenantHost(result.slug),
    message: "Workspace provisioned. Verification email sent (simulated in sandbox).",
  })
  if (login.ok) {
    const token = (login as { token?: string }).token!
    const cookieDomain = getCookieDomain(req.headers.get("host"))
    res.cookies.set(SESSION_COOKIE, token, {
      httpOnly: true, sameSite: "lax", path: "/", maxAge: AUTH_SESSION_TTL_SECONDS, secure: AUTH_COOKIE_SECURE,
      ...(cookieDomain ? { domain: cookieDomain } : {}),
    })
  }
  return res
})
