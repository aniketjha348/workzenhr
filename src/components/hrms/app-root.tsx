"use client"
// Session store (zustand) + tiny hash router + top-level AppRoot surface switcher.
//
// VIRTUAL-HOST MODEL (simulates production subdomains on a single origin):
//   #/www.workzenhr.in          → marketing site, workspace finder (#/…/login), signup
//   #/admin.workzenhr.in        → platform administration (guarded by platform session)
//   #/{slug}.workzenhr.in       → tenant workspace (guarded by that tenant's session)
//   #/{slug}.workzenhr.in/login → that workspace's sign-in page (email + password only)
// Legacy paths (#/login, #/signup, #/admin, #/app, #/) are redirected to their
// host equivalents on load. See src/lib/host.ts + ARCHITECTURE.md.
import { create } from "zustand"
import { useEffect, useState, useCallback } from "react"
import { api } from "@/lib/client/api"
import { parseHash, classifyHost, hostUrl, tenantHost, ADMIN_HOST, WWW_HOST } from "@/lib/host"

export interface SessionUser {
  id: string; email: string; name: string; role: string; roleLabel?: string
  employeeId?: string | null; status?: string
}
export interface SessionTenant { id: string; slug: string; name: string; status: string; branding: Record<string, unknown> }
export interface Session {
  authenticated: boolean
  surface: "platform" | "tenant" | null
  user?: SessionUser
  tenant?: SessionTenant
  permissions?: string[]
}

interface SessionStore {
  session: Session | null
  loading: boolean
  load: () => Promise<void>
  setSession: (s: Session | null) => void
  logout: () => Promise<void>
}

export const useSessionStore = create<SessionStore>((set) => ({
  session: null,
  loading: true,
  setSession: (s) => set({ session: s, loading: false }),
  load: async () => {
    try {
      const s = await api<Session>("/api/v1/auth/session")
      set({ session: s, loading: false })
    } catch {
      set({ session: { authenticated: false, surface: null }, loading: false })
    }
  },
  logout: async () => {
    await api("/api/v1/auth/logout", { method: "POST" })
    set({ session: { authenticated: false, surface: null }, loading: false })
  },
}))

// ---------------- hash router ----------------
export function useHashRoute(): [string, (to: string) => void] {
  const get = () => (typeof window === "undefined" ? "/" : (window.location.hash.replace(/^#/, "") || "/"))
  const [route, setRoute] = useState(get)
  useEffect(() => {
    const onChange = () => {
      setRoute(get())
      window.scrollTo(0, 0)
    }
    window.addEventListener("hashchange", onChange)
    return () => window.removeEventListener("hashchange", onChange)
  }, [])
  const navigate = useCallback((to: string) => {
    if (to.startsWith("#")) to = to.slice(1)
    if (get() === to) return
    window.location.hash = to
    window.scrollTo(0, 0)
  }, [])
  return [route, navigate]
}

// ---------------- app root ----------------
// Surface chunks are code-split: a marketing visitor never downloads or
// compiles the tenant workspace or platform console (Recharts, tables and
// all their weight live in their own chunks), and each surface bootstraps
// independently — the single biggest win for first paint, dev compile time
// per surface, and cold-start bundle cost when scaling.
import dynamic from "next/dynamic"
import { Spinner } from "@/components/hrms/spinner"

function SurfaceLoader() {
  return (
    <div className="flex min-h-screen items-center justify-center bg-white">
      <Spinner size="lg" />
    </div>
  )
}

const LandingPage = dynamic(() => import("@/components/hrms/landing"), { loading: SurfaceLoader })
const LoginView = dynamic(() => import("@/components/hrms/auth-views").then((m) => m.LoginView), { loading: SurfaceLoader })
const WorkspaceFinderView = dynamic(() => import("@/components/hrms/auth-views").then((m) => m.WorkspaceFinderView), { loading: SurfaceLoader })
const SignupView = dynamic(() => import("@/components/hrms/auth-views").then((m) => m.SignupView), { loading: SurfaceLoader })
const PlatformApp = dynamic(() => import("@/components/hrms/platform-app"), { loading: SurfaceLoader })
const TenantApp = dynamic(() => import("@/components/hrms/tenant-app"), { loading: SurfaceLoader })

export default function AppRoot() {
  const [route, navigate] = useHashRoute()
  const { session, loading, load } = useSessionStore()

  useEffect(() => { load() }, [load])

  const { host, path } = parseHash(route)
  const hk = classifyHost(host)

  // ---- legacy path redirects (old bookmarks: #/login, #/signup, #/admin, #/app) ----
  // ---- and unknown-host normalization (e.g. #/foo.example.com → www) ----
  const needsRedirect =
    (!route.includes(".") && (path === "/login" || path === "/signup" || path.startsWith("/admin") || path.startsWith("/app"))) ||
    (route.includes(".") && hk.kind === "invalid")

  useEffect(() => {
    if (!needsRedirect || loading) return
    if (route.includes(".") && hk.kind === "invalid") {
      return navigate(hostUrl(WWW_HOST, path === "/" ? "/" : path))
    }
    if (path === "/login") return navigate(hostUrl(WWW_HOST, "/login"))
    if (path === "/signup") return navigate(hostUrl(WWW_HOST, "/signup"))
    if (path.startsWith("/admin")) {
      const rest = path.replace(/^\/admin/, "")
      return navigate(hostUrl(ADMIN_HOST, rest || "/"))
    }
    if (path.startsWith("/app")) {
      // legacy #/app → the session's own workspace host (or the finder)
      if (session?.authenticated && session.surface === "tenant" && session.tenant) {
        return navigate(tenantHost(session.tenant.slug))
      }
      return navigate(hostUrl(WWW_HOST, "/login"))
    }
  }, [needsRedirect, loading, path, route, hk.kind, session, navigate])

  if (loading || needsRedirect) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-white">
        <Spinner size="lg" />
      </div>
    )
  }

  // ---------------- platform host: admin.workzenhr.in ----------------
  if (hk.kind === "admin") {
    if (path === "/login") return <LoginView navigate={navigate} mode="platform" />
    if (!session?.authenticated || session.surface !== "platform") return <LoginView navigate={navigate} mode="platform" />
    return <PlatformApp navigate={navigate} />
  }

  // ---------------- tenant host: {slug}.workzenhr.in ----------------
  if (hk.kind === "tenant") {
    const ownsHost = session?.authenticated && session.surface === "tenant" && session.tenant?.slug === hk.slug
    if (path === "/login" || !ownsHost) return <LoginView navigate={navigate} mode="tenant" workspaceSlug={hk.slug} />
    return <TenantApp navigate={navigate} />
  }

  // ---------------- marketing host: www.workzenhr.in ----------------
  if (path === "/login") return <WorkspaceFinderView navigate={navigate} />
  if (path === "/signup") return <SignupView navigate={navigate} />
  return <LandingPage navigate={navigate} session={session} />
}
