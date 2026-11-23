import { NextResponse } from "next/server"
import { destroySession, SESSION_COOKIE } from "@/lib/server/auth"
import { route } from "@/lib/server/api"
import { getCookieDomain } from "@/lib/server/env"

export const POST = route(async (req) => {
  const cookieHeader = req.headers.get("cookie") || ""
  const match = cookieHeader.match(new RegExp(`(?:^|;\\s*)${SESSION_COOKIE}=([^;]+)`))
  if (match) await destroySession(match[1])
  const res = NextResponse.json({ ok: true })
  const cookieDomain = getCookieDomain(req.headers.get("host"))
  if (cookieDomain) {
    res.cookies.set(SESSION_COOKIE, "", { httpOnly: true, path: "/", maxAge: 0, domain: cookieDomain })
  }
  res.cookies.set(SESSION_COOKIE, "", { httpOnly: true, path: "/", maxAge: 0 })
  return res
})
