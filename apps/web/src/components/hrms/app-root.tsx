"use client"
// Session store (zustand) + tiny hash router + top-level AppRoot surface switcher.
//
// VIRTUAL-HOST MODEL (simulates production subdomains on a single origin):
//   #/www.workzenhr.in          -> marketing site, workspace finder, signup
//   #/admin.workzenhr.in        -> platform administration (guarded by platform session)
//   #/{slug}.workzenhr.in       -> tenant workspace (guarded by that tenant session)
//   #/{slug}.workzenhr.in/login -> that workspace sign-in page (email + password only)
// Legacy paths (#/login, #/signup, #/admin, #/app, #/) are redirected to their
// host equivalents on load. See src/lib/host.ts + ARCHITECTURE.md.
import { useEffect } from "react"
import { parseHash, classifyHost, hostUrl, tenantHost, ADMIN_HOST } from "@/lib/host"
import { Spinner } from "@/components/hrms/spinner"
import { useHashRoute } from "@/components/hrms/app-root/route"
import { useSessionStore } from "@/components/hrms/app-root/session"
import { LandingPage, LoginView, SignupView, PlatformApp, TenantApp } from "@/components/hrms/app-root/surfaces"
import { WorkspaceFinder } from "@/components/hrms/landing/workspace-finder"

export { useHashRoute } from "@/components/hrms/app-root/route"
export { useSessionStore } from "@/components/hrms/app-root/session"
export type { Session, SessionUser, SessionTenant } from "@/components/hrms/app-root/session"

export default function AppRoot({ initialSection }: { initialSection?: string } = {}) {
  const [route, navigate] = useHashRoute()
  const { session, loading, load, error: sessionError } = useSessionStore()

  useEffect(() => { load() }, [load])

  const { host, path } = parseHash(route)
  const hk = classifyHost(host)

  // ---- legacy deep path redirects (old bookmarks: #/admin, #/app) ----
  // ---- and unknown-host normalization (e.g. #/foo.example.com → www) ----
  // ---- and unauthenticated bare subdomain redirect (e.g. acme.localhost:3000 / admin.localhost:3000 → /login) ----
  const needsRedirect =
    (!route.includes(".") && (path.startsWith("/admin") || path.startsWith("/app"))) ||
    (route.includes(".") && hk.kind === "invalid") ||
    (hk.kind === "tenant" && path === "/" && (!session?.authenticated || session.surface !== "tenant" || session.tenant?.slug !== hk.slug)) ||
    (hk.kind === "admin" && path === "/" && (!session?.authenticated || session.surface !== "platform"))

  useEffect(() => {
    if (!needsRedirect || loading) return
    if (hk.kind === "tenant" && path === "/") {
      if (typeof window !== "undefined" && window.location.pathname === "/") {
        try { window.history.replaceState(null, "", "/login") } catch {}
      }
      return navigate(hostUrl(tenantHost(hk.slug), "/login"))
    }
    if (hk.kind === "admin" && path === "/") {
      if (typeof window !== "undefined" && window.location.pathname === "/") {
        try { window.history.replaceState(null, "", "/login") } catch {}
      }
      return navigate(hostUrl(ADMIN_HOST, "/login"))
    }
    if (route.includes(".") && hk.kind === "invalid") {
      return navigate("/")
    }
    if (path.startsWith("/admin")) {
      const rest = path.replace(/^\/admin/, "")
      return navigate(hostUrl(ADMIN_HOST, rest || "/login"))
    }
    if (path.startsWith("/app")) {
      // legacy #/app → the session's own workspace host (or the finder)
      if (session?.authenticated && session.surface === "tenant" && session.tenant) {
        return navigate(tenantHost(session.tenant.slug))
      }
      return navigate("/finder")
    }
  }, [needsRedirect, loading, path, route, hk, session, navigate])

  const isSubdomainHost = hk.kind === "tenant" || hk.kind === "admin"
  if (needsRedirect || (loading && isSubdomainHost)) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-white">
        <Spinner size="lg" />
      </div>
    )
  }

  // ---------------- platform host: admin.workzenhr.in ----------------
  if (hk.kind === "admin") {
    const isPlatform = session?.authenticated && session.surface === "platform"
    if (path === "/login") {
      if (isPlatform) return <PlatformApp navigate={navigate} />
      return <LoginView navigate={navigate} mode="platform" />
    }
    if (!isPlatform) {
      if (typeof window !== "undefined" && window.location.pathname === "/") {
        try { window.history.replaceState(null, "", "/login") } catch {}
      }
      return <LoginView navigate={navigate} mode="platform" />
    }
    return <PlatformApp navigate={navigate} />
  }

  // ---------------- tenant host: {slug}.workzenhr.in ----------------
  if (hk.kind === "tenant") {
    const ownsHost = session?.authenticated && session.surface === "tenant" && session.tenant?.slug === hk.slug
    if (path === "/login") {
      if (ownsHost) return <TenantApp navigate={navigate} />
      return <LoginView navigate={navigate} mode="tenant" workspaceSlug={hk.slug} />
    }
    if (!ownsHost) {
      if (typeof window !== "undefined" && window.location.pathname === "/") {
        try { window.history.replaceState(null, "", "/login") } catch {}
      }
      return <LoginView navigate={navigate} mode="tenant" workspaceSlug={hk.slug} />
    }
    return <TenantApp navigate={navigate} />
  }

  // An auth/DB outage is not a logout: show it and offer a retry rather than
  // bouncing the user to /login (the server answers 503 AUTH_BACKEND_UNAVAILABLE).
  if (!loading && !session && sessionError) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-stone-50 px-6">
        <div className="max-w-md space-y-3 rounded-xl border border-stone-200 bg-white p-6 text-center shadow-sm">
          <h1 className="text-lg font-semibold text-stone-900">Can’t reach the server</h1>
          <p className="text-sm text-stone-600">
            We could not load your session. You have not been signed out — this is usually a temporary outage.
          </p>
          <p className="text-xs text-stone-400">{sessionError}</p>
          <button
            type="button"
            onClick={() => void load()}
            className="mt-2 rounded-md bg-emerald-700 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-800"
          >
            Try again
          </button>
        </div>
      </div>
    )
  }


  // ---------------- marketing host: www.workzenhr.in ----------------
  if (path === "/signup") return <SignupView navigate={navigate} />
  if (path === "/finder" || (initialSection === "finder" && path === "/")) {
    return <WorkspaceFinder navigate={navigate} />
  }
  const sectionPath = path === "/solutions" ? "/industries" : path
  const resolvedFromPath = ["/features", "/compliance", "/pricing", "/faq"]
    .includes(sectionPath) ? sectionPath.slice(1) : null
  const isBrowserRoot = typeof window !== "undefined" && window.location.pathname === "/" && path === "/"
  const marketingSection = resolvedFromPath ?? (isBrowserRoot ? "home" : (initialSection && initialSection !== "finder" ? initialSection : "home"))
  return <LandingPage navigate={navigate} session={session} section={marketingSection} />
}
