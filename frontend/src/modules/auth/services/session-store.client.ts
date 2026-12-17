"use client";

// WorkZen HR — global client state (Zustand): session + UI state.
import { create } from "zustand";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { clearClientCache } from "@/shared/utils/query-client.client";
import { navigate } from "@/components/layout/router.client";
import { safeNextPath } from "@/modules/auth/services/login-redirect.client";
import type { MePayload, TenantSessionPayload, PlatformSessionPayload } from "@/modules/auth/types";

// Identity fingerprint covering both authorization domains (tenant id + user
// id, platform user id). Empty when there is no signed-in identity.
function sessionIdentityKey(me: MePayload | null): string {
  if (!me) return "";
  const tenant = me.tenant ? `${me.tenant.tenant.id}:${me.tenant.user.id}` : "";
  const platform = me.platform ? me.platform.user.id : "";
  return `${tenant}|${platform}`;
}

// Privacy guard for the query cache: if the signed-in identity changes to a
// DIFFERENT user/tenant, drop all cached queries so the previous session's
// data can't be served to the new user (within staleTime) on a shared device.
// Same-identity refreshes (e.g. settings branding update) keep the cache.
// No previous identity (initial bootstrap via refresh(), or right after
// logout already cleared) means there is no prior user's data to drop.
function clearCacheIfIdentityChanged(previous: MePayload | null, next: MePayload | null): void {
  const previousKey = sessionIdentityKey(previous);
  if (!previousKey || previousKey === sessionIdentityKey(next)) return;
  clearClientCache();
}

interface SessionState {
  status: "loading" | "ready";
  me: MePayload | null;
  sidebarCollapsed: boolean;
  bootstrap: () => Promise<void>;
  setMe: (me: MePayload) => void;
  refresh: () => Promise<void>;
  logout: (
    scope: "tenant" | "platform",
    options?: { next?: string; reason?: "expired" },
  ) => Promise<void>;
  toggleSidebar: () => void;
}

export const useSessionStore = create<SessionState>((set, get) => ({
  status: "loading",
  me: null,
  sidebarCollapsed: false,

  bootstrap: async () => {
    if (get().status === "ready") return;
    await get().refresh();
  },

  refresh: async () => {
    let me: MePayload;
    try {
      me = await api.get<MePayload>("/api/v1/auth/me");
    } catch (error) {
      // Only an authentication rejection means "signed out". A network blip or
      // a backend 5xx used to clear the session too, bouncing every user to the
      // login page during an outage; keep the last known identity instead and
      // let the next refresh (or a query retry) heal it.
      const signedOut = error instanceof ApiClientError
        && (error.status === 401 || error.status === 403);
      const previous = get().me;
      if (previous && !signedOut) {
        set({ me: previous, status: "ready" });
        return;
      }
      me = { userType: "none", tenant: null, platform: null };
    }
    // Login/signup/platform-login (and bootstrap) reload state via refresh();
    // clear cached data if this fetch lands on a different identity than the
    // one previously in the store. Bootstrap starts from me=null, so the
    // guard is a no-op there.
    clearCacheIfIdentityChanged(get().me, me);
    set({ me, status: "ready" });
  },

  setMe: (me) => {
    // No current callers (login pages use refresh()), but guard anyway: if a
    // future caller lands a different user/tenant here, the previous
    // session's cached queries must not survive into the new session.
    clearCacheIfIdentityChanged(get().me, me);
    set({ me, status: "ready" });
  },

  logout: async (scope, options) => {
    try {
      await api.post("/api/v1/auth/logout", { scope });
    } catch {
      /* best effort */
    }
    // Privacy: drop every cached query BEFORE refreshing/navigating so no
    // previous-session data (employees, payslips, …) can be shown to the next
    // user on this device while queries refetch. Clearing all is also correct
    // for the dual-domain case: logging out of one scope while the other
    // session remains — its queries simply refetch fresh.
    clearClientCache();
    // Re-fetch: the other authorization domain (if any) stays alive.
    await get().refresh();
    const params = new URLSearchParams();
    const next = safeNextPath(options?.next);
    if (next) params.set("next", next);
    if (options?.reason) params.set("reason", options.reason);
    const query = params.toString();
    const loginPath = scope === "platform" ? "/admin/login" : "/login";
    navigate(query ? `${loginPath}?${query}` : loginPath, { replace: true });
  },

  toggleSidebar: () => set((s) => ({ sidebarCollapsed: !s.sidebarCollapsed })),
}));

// ---------- Typed selectors ----------
// /auth/me carries both authorization domains; pick the relevant one.

export function useTenantSession(): TenantSessionPayload | null {
  const me = useSessionStore((s) => s.me);
  if (me && me.userType !== "none" && me.tenant) return me.tenant;
  return null;
}

export function usePlatformSession(): PlatformSessionPayload | null {
  const me = useSessionStore((s) => s.me);
  if (me && me.userType !== "none" && me.platform) return me.platform;
  return null;
}

const EMPTY_PERMISSIONS: string[] = [];

export function usePermissions(): string[] {
  const me = useSessionStore((s) => s.me);
  if (me && me.userType !== "none" && me.tenant) return me.tenant.permissions;
  return EMPTY_PERMISSIONS;
}
