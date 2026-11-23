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
