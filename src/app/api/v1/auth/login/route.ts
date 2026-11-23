import { z } from "zod"
import { NextResponse } from "next/server"
import { loginPlatformUser, loginTenantUser, checkRateLimit, clearRateLimit, SESSION_COOKIE, resolveVirtualHost } from "@/lib/server/auth"
import { route, fail, clientIp, parseBody, auditPlatform, auditTenant } from "@/lib/server/api"
import { AUTH_SESSION_TTL_SECONDS, AUTH_COOKIE_SECURE, AUTH_LOGIN_RATE_LIMIT_MAX, AUTH_LOGIN_RATE_LIMIT_WINDOW_MS } from "@/lib/server/env"
import { tenantHost } from "@/lib/host"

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

  // The virtual host decides which kind of identity may sign in here —
  // exactly like production subdomains. No subdomain field in the form.
  if (host.kind === "www") {
    return fail(400, "Choose your workspace first — start from the workspace finder.", "WORKSPACE_REQUIRED")
  }

  // brute-force protection per ip+email (rate limits from env)
  const rlKey = `login:${ip}:${email}`
  if (!checkRateLimit(rlKey, AUTH_LOGIN_RATE_LIMIT_MAX, AUTH_LOGIN_RATE_LIMIT_WINDOW_MS)) {
    return fail(429, "Too many attempts. Please wait a few minutes and try again.", "RATE_LIMITED")
  }

  const result =
    host.kind === "admin"
      ? await loginPlatformUser(email, body.password, ip)
      : host.kind === "tenant"
        ? // host-derived slug: accounts of other workspaces simply do not exist here
          await loginTenantUser(email, body.password, host.slug, ip)
        : // no virtual-host transport (direct API tests): legacy body-driven mode
          body.mode === "platform"
            ? await loginPlatformUser(email, body.password, ip)
            : await loginTenantUser(email, body.password, body.workspace, ip)

  if (!result.ok) {
    // Host-scoped logins return a generic message to avoid account enumeration;
    // the legacy body-slug path keeps its explicit mismatch message.
    const generic = host.kind === "tenant" || host.kind === "admin"
    return fail(401,
      result.reason === "TENANT_MISMATCH" && !generic
        ? "This account does not belong to that workspace."
        : result.reason === "SUSPENDED"
          ? "This account is suspended. Contact your administrator."
          : "Invalid email or password.",
      result.reason,
    )
  }
  clearRateLimit(rlKey)

  const token = (result as { token?: string }).token!
  const res = NextResponse.json({
    kind: result.ctx!.kind,
    user: result.ctx!.user,
    tenant: result.ctx!.kind === "TENANT" ? result.ctx!.tenant : null,
    redirect: result.ctx!.kind === "PLATFORM" ? "admin.workzenhr.in" : tenantHost(result.ctx!.kind === "TENANT" ? (result.ctx as { tenant: { slug: string } }).tenant.slug : ""),
  })
  res.cookies.set(SESSION_COOKIE, token, {
    httpOnly: true, sameSite: "lax", path: "/", maxAge: AUTH_SESSION_TTL_SECONDS,
    // secure in production (HTTPS-only cookie); configurable via env
    secure: AUTH_COOKIE_SECURE,
  })

  if (result.ctx!.kind === "PLATFORM") {
    await auditPlatform({ email, role: result.ctx!.user.role }, "platform.login")
  } else {
    const tctx = result.ctx as Extract<typeof result.ctx, { kind: "TENANT" }>
    await auditTenant(tctx.tenant.id, { email, role: tctx.user.role }, "auth.login")
  }
  return res
})
