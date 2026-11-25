import { NextResponse } from "next/server"
import { destroySession, extractSessionToken, SESSION_COOKIE } from "@/lib/server/auth"
import { route } from "@/lib/server/api"
import { AUTH_COOKIE_SECURE, getCookieDomain } from "@/lib/server/env"

export const POST = route(async (req) => {
  const token = extractSessionToken(req)
  if (token) await destroySession(token)
  const res = NextResponse.json({ ok: true })
  const cookieDomain = getCookieDomain(req.headers.get("host"))
  if (cookieDomain) {
    res.cookies.set(SESSION_COOKIE, "", { httpOnly: true, sameSite: "lax", secure: AUTH_COOKIE_SECURE, path: "/", maxAge: 0, domain: cookieDomain })
  }
  res.cookies.set(SESSION_COOKIE, "", { httpOnly: true, sameSite: "lax", secure: AUTH_COOKIE_SECURE, path: "/", maxAge: 0 })
  return res
})
