// WorkZen HR — PWA client helpers (#67).
//
// Browser-only helpers around public/sw.js. The service worker caches only
// static app resources and the generic app shell; this module clears those
// caches at the privacy boundaries (logout, session expiry, identity/tenant
// switch — all funnel through clearClientCache()) and nothing here ever
// touches API data.

/** Cache-name prefix used by public/sw.js — keep in sync with its CACHE_PREFIX. */
export const APP_SHELL_CACHE_PREFIX = "wz-";

export function isServiceWorkerSupported(): boolean {
  return typeof navigator !== "undefined" && "serviceWorker" in navigator;
}

/**
 * Drops every service-worker cache and asks the active worker to drop its
 * in-memory cache map too. Safe to call anywhere (no-op on the server or in
 * browsers without Cache Storage).
 */
export function clearAppShellCaches(): void {
  if (typeof window === "undefined") return;
  try {
    if (isServiceWorkerSupported()) {
      navigator.serviceWorker.controller?.postMessage({ type: "CLEAR_CACHES" });
    }
  } catch {
    /* best effort */
  }
  try {
    if (typeof caches !== "undefined") {
      void caches
        .keys()
        .then((keys) =>
          Promise.all(
            keys
              .filter((key) => key.startsWith(APP_SHELL_CACHE_PREFIX))
              .map((key) => caches.delete(key))
          )
        )
        .catch(() => {});
    }
  } catch {
    /* best effort */
  }
}
