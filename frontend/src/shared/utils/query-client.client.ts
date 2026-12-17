// WorkZen HR — shared TanStack Query client (browser singleton).
//
// Plain module (no "use client", no server-only imports) so it can be imported
// by both the React tree (app-root) and the zustand session store. Keeping a
// single module-level instance lets the store clear the cache on logout /
// identity change — see clearClientCache() below.
import { QueryClient, onlineManager } from "@tanstack/react-query";
import { getConnectivityState, subscribeConnectivity } from "@/shared/utils/connectivity";
import { clearAppShellCaches } from "@/shared/pwa/pwa-client";

// Wire TanStack Query's onlineManager to the same connectivity store that
// drives the OfflineBanner (#34): offline pauses queries and mutations; the
// online event resumes them automatically with no manual reload.
if (typeof window !== "undefined") {
  onlineManager.setEventListener((setOnline) => {
    setOnline(getConnectivityState() !== "offline");
    return subscribeConnectivity(() => {
      setOnline(getConnectivityState() !== "offline");
    });
  });
}

/** Retries for transient network/5xx failures before surfacing an error. */
const MAX_TRANSIENT_RETRIES = 2;

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      // Retry transient network/5xx failures with exponential backoff, never
      // 4xx (auth, validation, 404 will not fix themselves and retrying only
      // delays the error UI). Queries also pause while offline (networkMode
      // "online") and resume on reconnect via onlineManager above.
      networkMode: "online",
      retry: (failureCount, error) => {
        const status = (error as { status?: number } | null)?.status;
        if (typeof status === "number" && status >= 400 && status < 500) return false;
        return failureCount < MAX_TRANSIENT_RETRIES;
      },
      retryDelay: (attemptIndex) => Math.min(1000 * 2 ** attemptIndex, 8000),
      refetchOnWindowFocus: false,
      staleTime: 15_000,
    },
  },
});

/**
 * Drop every cached query and mutation (privacy boundary between sessions).
 * Cancel in-flight queries first: clear() alone does not stop a fetch that
 * started before logout from resolving afterwards and repopulating the
 * cache with the previous session's data.
 */
export function clearClientCache(): void {
  void queryClient.cancelQueries().finally(() => queryClient.clear());
  // Service-worker static/shell caches are session-scoped too (#67):
  // logout, session expiry and tenant/user switch all funnel through here.
  clearAppShellCaches();
}
