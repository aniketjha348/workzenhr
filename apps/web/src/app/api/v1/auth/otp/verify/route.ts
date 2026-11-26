import { z } from "zod"
import { NextResponse } from "next/server"
import { route, parseBody, clientIp, fail } from "@/lib/server/api"
import { resolveVirtualHost, SESSION_COOKIE } from "@/lib/server/auth"
import { verifyOtp } from "@/lib/server/otp"
import { checkRateLimit } from "@/lib/server/rate-limit"
import {
  AUTH_SESSION_TTL_SECONDS,
  AUTH_COOKIE_SECURE,
  getCookieDomain,
} from "@/lib/server/env"

const schema = z.object({
  identifier: z.string().min(3, "Identifier is required"),
  code: z.string().min(4, "Enter valid 6-digit OTP code"),
  workspace: z.string().optional(),
})

export const POST = route(async (req) => {
  const ip = clientIp(req)
  const userAgent = req.headers.get("user-agent") || undefined
  const body = await parseBody(req, schema)
  const host = resolveVirtualHost(req)

  // Rate limit: max 5 verification attempts per 5 minutes to prevent brute-forcing
  const normalizedIdentifier = body.identifier.trim().toLowerCase()
  // The identifier bucket is authoritative; X-Forwarded-For is client-controlled.
  const limitKey = `verify:id:${normalizedIdentifier}`
  const limit = await checkRateLimit(limitKey, 5, 300)
  if (!limit.success) {
    return fail(
      429,
      `Too many failed attempts. Account verification is locked for ${limit.resetInSeconds}s.`,
      "RATE_LIMITED"
    )
  }

  // Mirror of /otp/send: the workspace must be explicit (host or slug).
  if (resolveVirtualHost(req).kind !== "tenant" && resolveVirtualHost(req).kind !== "admin" && !body.workspace?.trim()) {
    return fail(400, "Enter your workspace to sign in with an OTP (e.g. acme).", "WORKSPACE_REQUIRED")
  }

  const result = await verifyOtp({
    identifier: body.identifier,
    code: body.code,
    workspace: body.workspace,
    host,
    ip,
    userAgent,
  })

  const res = NextResponse.json({
    ok: true,
    kind: result.kind,
    user: result.user,
    tenant: result.tenant,
    redirect: result.redirect,
    // Native clients opt in via the client header to receive their session token.
    ...(req.headers.get("x-workzen-client") === "mobile" ? { token: result.token } : {}),
  })

  const cookieDomain = getCookieDomain(req.headers.get("host"))
  res.cookies.set(SESSION_COOKIE, result.token, {
    httpOnly: true,
    sameSite: "lax",
    path: "/",
    maxAge: AUTH_SESSION_TTL_SECONDS,
    secure: AUTH_COOKIE_SECURE,
    ...(cookieDomain ? { domain: cookieDomain } : {}),
  })

  return res
})
