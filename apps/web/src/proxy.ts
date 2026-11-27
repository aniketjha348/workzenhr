import { NextResponse, type NextRequest } from "next/server"
import { classifyHost } from "@/lib/host"

// Resolve subdomain roots before rendering so marketing preloads are not sent to login-only routes.
export function proxy(request: NextRequest) {
  const { kind } = classifyHost(request.headers.get("host") ?? request.nextUrl.hostname)
  if (kind !== "admin" && kind !== "tenant") return NextResponse.next()

  // A returning user with a session keeps the workspace at "/" - no bounce to
  // /login on every refresh. A stale cookie is handled client-side.
  if (request.cookies.has("mhr_session")) return NextResponse.next()

  const loginUrl = request.nextUrl.clone()
  loginUrl.pathname = "/login"
  loginUrl.search = ""
  return NextResponse.redirect(loginUrl)
}

export const config = {
  matcher: "/",
}
