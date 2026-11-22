import { z } from "zod"
import { NextResponse } from "next/server"
import { loginPlatformUser, loginTenantUser, checkRateLimit, clearRateLimit, SESSION_COOKIE } from "@/lib/server/auth"
import { route, fail, clientIp, parseBody, auditPlatform, auditTenant } from "@/lib/server/api"

const schema = z.object({
  mode: z.enum(["platform", "tenant"]),
  email: z.string().email("Enter a valid email address"),
  password: z.string().min(1, "Password is required"),
  workspace: z.string().optional(),
})

export const POST = route(async (req) => {
  const ip = clientIp(req)
  const body = await parseBody(req, schema)
  const email = body.email.toLowerCase()

  // brute-force protection per ip+email
  const rlKey = `login:${ip}:${email}`
  if (!checkRateLimit(rlKey, 10, 5 * 60 * 1000)) {
    return fail(429, "Too many attempts. Please wait a few minutes and try again.", "RATE_LIMITED")
  }

  const result = body.mode === "platform"
    ? await loginPlatformUser(email, body.password, ip)
    : await loginTenantUser(email, body.password, body.workspace, ip)

  if (!result.ok) {
    return fail(401,
      result.reason === "TENANT_MISMATCH"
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
    redirect: result.ctx!.kind === "PLATFORM" ? "#/admin" : "#/app",
  })
  res.cookies.set(SESSION_COOKIE, token, {
    httpOnly: true, sameSite: "lax", path: "/", maxAge: 7 * 24 * 60 * 60,
    // secure: true in production (HTTPS); the sandbox preview serves plain HTTP
    secure: false,
  })

  if (result.ctx!.kind === "PLATFORM") {
    await auditPlatform({ email, role: result.ctx!.user.role }, "platform.login")
  } else {
    const tctx = result.ctx as Extract<typeof result.ctx, { kind: "TENANT" }>
    await auditTenant(tctx.tenant.id, { email, role: tctx.user.role }, "auth.login")
  }
  return res
})
