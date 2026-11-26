"use client"
// Session store (zustand) + session types.
import { create } from "zustand"
import { api } from "@/lib/client/api"

export interface SessionUser {
  id: string; email: string; name: string; role: string; roleLabel?: string
  employeeId?: string | null; status?: string
}
export interface SessionTenant { id: string; slug: string; name: string; status: string; branding: Record<string, unknown> }
export interface SessionPlan {
  code: string; name: string; status: string; billingCycle: string
  renewsAt: string | null; trialEndsAt: string | null
  modules: string[]
}
export interface Session {
  authenticated: boolean
  surface: "platform" | "tenant" | null
  user?: SessionUser
  tenant?: SessionTenant
  plan?: SessionPlan | null
  permissions?: string[]
  /** Nav keys switched off platform-wide by feature flags (e.g. "ess", "documents"). */
  disabledNavKeys?: string[]
}

interface SessionStore {
  session: Session | null
  loading: boolean
  load: () => Promise<void>
  setSession: (s: Session | null) => void
  /** Set only when the session could not be loaded (network/auth outage). */
  error: string | null
  logout: () => Promise<void>
}

export const useSessionStore = create<SessionStore>((set) => ({
  session: null,
  loading: true,
  error: null,
  setSession: (s) => set({ session: s, loading: false }),
  load: async () => {
    try {
      const s = await api<Session>("/api/v1/auth/session")
      set({ session: s, loading: false, error: null })
    } catch (error) {
      // The server answers 503 AUTH_BACKEND_UNAVAILABLE when the auth store is
      // down. Treating that as "signed out" silently logged users out during an
      // incident; keep the failure visible so the shell can offer a retry.
      const message = error instanceof Error ? error.message : "Unable to reach the server"
      set({ session: null, loading: false, error: message })
    }
  },
  logout: async () => {
    await api("/api/v1/auth/logout", { method: "POST" })
    set({ session: { authenticated: false, surface: null }, loading: false, error: null })
  },
}))
