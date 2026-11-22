import { NextResponse } from "next/server"
import { destroySession, SESSION_COOKIE } from "@/lib/server/auth"
import { route } from "@/lib/server/api"

export const POST = route(async (req) => {
  const cookieHeader = req.headers.get("cookie") || ""
  const match = cookieHeader.match(new RegExp(`(?:^|;\\s*)${SESSION_COOKIE}=([^;]+)`))
  if (match) await destroySession(match[1])
  const res = NextResponse.json({ ok: true })
  res.cookies.set(SESSION_COOKIE, "", { httpOnly: true, path: "/", maxAge: 0 })
  return res
})
