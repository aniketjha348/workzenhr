import { z } from "zod"
import { NextResponse } from "next/server"
import { loginPlatformUser, loginTenantUser, SESSION_COOKIE, resolveVirtualHost } from "@/lib/server/auth"
import { checkRateLimit, clearRateLimit } from "@/lib/server/rate-limit"
import { route, fail, clientIp, parseBody, auditPlatform, auditTenant } from "@/lib/server/api"
import { getGlobalSettings } from "@/lib/server/global-settings"
import { AUTH_SESSION_TTL_SECONDS, AUTH_COOKIE_SECURE, AUTH_LOGIN_RATE_LIMIT_MAX, AUTH_LOGIN_RATE_LIMIT_WINDOW_MS, getCookieDomain } from "@/lib/server/env"
import { tenantHost, ADMIN_HOST } from "@/lib/host"

const schema = z.object({
  // Legacy transports may still send mode/workspace; the virtual host takes
  // precedence when present (it is the source of truth in production too).
  mode: z.enum(["platform", "tenant"]).optional(),
  email: z.string().email("Enter a valid email address"),
  password: z.string().min(1, "Password is required"),
  workspace: z.string().optional(),
})

export const POST = route(async (req) => {
  const ip = clientIp(req)
  const body = await parseBody(req, schema)
  const email = body.email.toLowerCase()
  const host = resolveVirtualHost(req)

  // brute-force protection per ip+email (rate limits from env)
  // Account-keyed limit cannot be bypassed by rotating X-Forwarded-For.
  const accountKey = `login:account:${email}`
  const ipKey = `login:ip:${ip}:${email}`
  const windowSeconds = AUTH_LOGIN_RATE_LIMIT_WINDOW_MS / 1000
  const [accountLimit, ipLimit] = await Promise.all([
    checkRateLimit(accountKey, AUTH_LOGIN_RATE_LIMIT_MAX, windowSeconds),
    checkRateLimit(ipKey, AUTH_LOGIN_RATE_LIMIT_MAX, windowSeconds),
  ])
  if (!accountLimit.success || !ipLimit.success) {
    return fail(429, "Too many attempts. Please wait a few minutes and try again.", "RATE_LIMITED")
  }

  // Universal authentication resolution:
  // - On admin host: platform user login
  // - On tenant host: scoped tenant user login
  // - On marketing/apex (www or localhost:3000): automatically resolve platform or tenant user
  let result =
    host.kind === "admin"
      ? await loginPlatformUser(email, body.password, ip)
      : host.kind === "tenant"
        ? await loginTenantUser(email, body.password, host.slug, ip)
        : null

  if (!result) {
    // Universal login resolution on apex/www
    const platformCandidate = await loginPlatformUser(email, body.password, ip)
    if (platformCandidate.ok) {
      result = platformCandidate
    } else {
      result = await loginTenantUser(email, body.password, body.workspace, ip)
    }
  }

  if (!result.ok && host.kind !== "tenant" && host.kind !== "admin" && !body.workspace) {
    // Apex/www: a tenant account cannot be resolved without a workspace, and we
    // must not scan every tenant to guess one. Say so explicitly.
    return fail(401, "Enter your workspace name to sign in.", "WORKSPACE_REQUIRED")
  }

  if (!result.ok) {
    // Host-scoped logins return a generic message to avoid account enumeration;
    // the legacy body-slug path keeps its explicit mismatch message.
    const generic = host.kind === "tenant" || host.kind === "admin"
    if (generic) {
      return fail(401, "Invalid email or password.", "INVALID")
    }
    return fail(401,
      result.reason === "TENANT_MISMATCH"
        ? "This account does not belong to that workspace."
        : result.reason === "SUSPENDED"
          ? "This account is suspended. Contact your administrator."
          : result.reason === "INVITED"
            ? "Please accept your invitation before signing in."
            : "Invalid email or password.",
      result.reason,
    )
  }

  // Maintenance mode blocks tenant logins only — platform staff must always be
  // able to sign in to turn it off again.
  if (result.ctx!.kind === "TENANT") {
    const settings = await getGlobalSettings()
    if (settings.maintenanceMode) {
      return fail(503, "WorkZenHR is under scheduled maintenance. Please try again shortly.", "MAINTENANCE")
    }
  }
  await Promise.all([clearRateLimit(accountKey), clearRateLimit(ipKey)])

  const token = (result as { token?: string }).token!
  const res = NextResponse.json({
    kind: result.ctx!.kind,
    user: result.ctx!.user,
    tenant: result.ctx!.kind === "TENANT" ? result.ctx!.tenant : null,
    redirect: result.ctx!.kind === "PLATFORM" ? ADMIN_HOST : tenantHost(result.ctx!.kind === "TENANT" ? (result.ctx as { tenant: { slug: string } }).tenant.slug : ""),
    // Native clients cannot rely on httpOnly cookies; they opt in explicitly
    // via the client header and receive their own session token in the body.
    ...(req.headers.get("x-workzen-client") === "mobile" ? { token } : {}),
  })
  const cookieDomain = getCookieDomain(req.headers.get("host"))
  res.cookies.set(SESSION_COOKIE, token, {
    httpOnly: true, sameSite: "lax", path: "/", maxAge: AUTH_SESSION_TTL_SECONDS,
    // secure in production (HTTPS-only cookie); configurable via env
    secure: AUTH_COOKIE_SECURE,
    ...(cookieDomain ? { domain: cookieDomain } : {}),
  })

  if (result.ctx!.kind === "PLATFORM") {
    await auditPlatform({ email, role: result.ctx!.user.role }, "platform.login")
  } else {
    const tctx = result.ctx as Extract<typeof result.ctx, { kind: "TENANT" }>
    await auditTenant(tctx.tenant.id, { email, role: tctx.user.role }, "auth.login")
  }
  return res
})
