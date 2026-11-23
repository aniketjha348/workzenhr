import { z } from "zod"
import { NextResponse } from "next/server"
import { provisionTenant, validateSlug } from "@/lib/server/provisioning"
import { route, ok, fail, clientIp, parseBody, auditPlatform } from "@/lib/server/api"
import { SESSION_COOKIE, loginTenantUser } from "@/lib/server/auth"
import { AUTH_SESSION_TTL_SECONDS, AUTH_COOKIE_SECURE } from "@/lib/server/env"
import { tenantHost } from "@/lib/host"

const schema = z.object({
  orgName: z.string().min(2, "Organization name is required").max(80),
  slug: z.string().min(2, "Workspace subdomain is required").max(30),
  ownerName: z.string().min(2, "Your name is required").max(80),
  email: z.string().email("Enter a valid work email"),
  password: z.string().min(8, "Password must be at least 8 characters"),
  planCode: z.enum(["STARTER", "PROFESSIONAL", "BUSINESS", "ENTERPRISE"]),
})

export const POST = route(async (req) => {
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
    password: body.password,
    planCode: body.planCode,
    trial: true,
  })

  await auditPlatform({ email: body.email, role: "TENANT_OWNER" }, "tenant.self_registered", {
    entityType: "Tenant", entityId: result.tenantId, tenantSlug: result.slug,
    meta: { planCode: body.planCode },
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
    res.cookies.set(SESSION_COOKIE, token, { httpOnly: true, sameSite: "lax", path: "/", maxAge: AUTH_SESSION_TTL_SECONDS, secure: AUTH_COOKIE_SECURE })
  }
  return res
})
