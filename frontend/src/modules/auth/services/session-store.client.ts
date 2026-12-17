"use client";

// WorkZen HR — global client state (Zustand): session + UI state.
import { create } from "zustand";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { clearClientCache } from "@/shared/utils/query-client.client";
import { navigate } from "@/components/layout/router.client";
import { safeNextPath } from "@/modules/auth/services/login-redirect.client";
import type { MePayload, TenantSessionPayload, PlatformSessionPayload } from "@/modules/auth/types";
import { publishSessionSync } from "@/modules/auth/services/session-sync.client";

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
  syncFromAnotherTab: () => Promise<void>;
  logout: (
    scope: "tenant" | "platform",
    options?: { next?: string; reason?: "expired" },
  ) => Promise<void>;
  toggleSidebar: () => void;
}

export const useSessionStore = create<SessionState>((set, get) => {
  const refreshSession = async (broadcastOnIdentityChange: boolean) => {
    let me: MePayload;
    const previous = get().me;
    try {
      me = await api.get<MePayload>("/api/v1/auth/me");
    } catch (error) {
      // Only an authentication rejection means "signed out". A network blip or
      // backend 5xx keeps the last known identity; the server remains the source
      // of truth and a later refresh can heal it.
      const signedOut = error instanceof ApiClientError
        && (error.status === 401 || error.status === 403);
      if (previous && !signedOut) {
        set({ me: previous, status: "ready" });
        return;
      }
      me = { userType: "none", tenant: null, platform: null };
    }

    const identityChanged = sessionIdentityKey(previous) !== sessionIdentityKey(me);
    clearCacheIfIdentityChanged(previous, me);
    set({ me, status: "ready" });
    if (identityChanged && broadcastOnIdentityChange) publishSessionSync();
  };

  return {
    status: "loading",
    me: null,
    sidebarCollapsed: false,

    bootstrap: async () => {
      if (get().status === "ready") return;
      await refreshSession(true);
    },

    refresh: async () => {
      await refreshSession(true);
    },

    syncFromAnotherTab: async () => {
      // Never rebroadcast this refresh; otherwise two tabs can create a
      // message loop. The remote tab has already cleared its private cache.
      clearClientCache();
      await refreshSession(false);
    },

    setMe: (me) => {
      const previous = get().me;
      const identityChanged = sessionIdentityKey(previous) !== sessionIdentityKey(me);
      clearCacheIfIdentityChanged(previous, me);
      set({ me, status: "ready" });
      if (identityChanged) publishSessionSync();
    },

    logout: async (scope, options) => {
      try {
        await api.post("/api/v1/auth/logout", { scope });
      } catch {
        /* best effort */
      }
      // Tell sibling tabs to drop cached HR data and re-check the server
      // session. The signal contains no credentials or identity information.
      clearClientCache();
      publishSessionSync();
      await refreshSession(false);

      const params = new URLSearchParams();
      const next = safeNextPath(options?.next);
      if (next) params.set("next", next);
      if (options?.reason) params.set("reason", options.reason);
      const query = params.toString();
      const loginPath = scope === "platform" ? "/admin/login" : "/login";
      navigate(query ? `${loginPath}?${query}` : loginPath, { replace: true });
    },

    toggleSidebar: () => set((s) => ({ sidebarCollapsed: !s.sidebarCollapsed })),
  };
});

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
