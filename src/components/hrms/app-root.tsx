"use client"
// Session store (zustand) + tiny hash router + top-level AppRoot surface switcher.
// Surfaces: marketing (#/), auth (#/login, #/signup), platform admin (#/admin/*),
// tenant workspace (#/app/*). Only "/" exists as a real page route — the sandbox
// gateway exposes a single URL, so surfaces are hash-routed (see ARCHITECTURE.md
// for the production subdomain mapping).
import { create } from "zustand"
import { useEffect, useState, useCallback } from "react"
import { api } from "@/lib/client/api"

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
import LandingPage from "@/components/hrms/landing"
import { LoginView, SignupView } from "@/components/hrms/auth-views"
import PlatformApp from "@/components/hrms/platform-app"
import TenantApp from "@/components/hrms/tenant-app"
import { Spinner } from "@/components/hrms/spinner"

export default function AppRoot() {
  const [route, navigate] = useHashRoute()
  const { session, loading, load } = useSessionStore()

  useEffect(() => { load() }, [load])

  if (loading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-white">
        <Spinner size="lg" />
      </div>
    )
  }

  const path = route.split("?")[0]

  // guard: admin surface requires platform session
  if (path.startsWith("/admin")) {
    if (!session?.authenticated || session.surface !== "platform") return <LoginView navigate={navigate} mode="platform" />
    return <PlatformApp navigate={navigate} />
  }
  // guard: tenant surface requires tenant session
  if (path.startsWith("/app")) {
    if (!session?.authenticated || session.surface !== "tenant") return <LoginView navigate={navigate} mode="tenant" />
    return <TenantApp navigate={navigate} />
  }
  if (path === "/login") return <LoginView navigate={navigate} mode={new URLSearchParams(route.split("?")[1] || "").get("mode") === "platform" ? "platform" : "tenant"} />
  if (path === "/signup") return <SignupView navigate={navigate} />
  return <LandingPage navigate={navigate} session={session} />
}
