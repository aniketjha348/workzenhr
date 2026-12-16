// WorkZen HR — shared TanStack Query client (browser singleton).
//
// Plain module (no "use client", no server-only imports) so it can be imported
// by both the React tree (app-root) and the zustand session store. Keeping a
// single module-level instance lets the store clear the cache on logout /
// identity change — see clearClientCache() below.
import { QueryClient } from "@tanstack/react-query";

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      // Retry once on network/5xx, never on 4xx (auth, validation, 404 will
      // not fix themselves and retrying only delays the error UI).
      retry: (failureCount, error) => {
        const status = (error as { status?: number } | null)?.status;
        if (typeof status === "number" && status >= 400 && status < 500) return false;
        return failureCount < 1;
      },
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
}
