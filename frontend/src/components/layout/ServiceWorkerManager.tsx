"use client";

// Registers public/sw.js in production and surfaces the update-available flow
// (#67): when a new worker has installed (and an older one still controls the
// page) a persistent toast offers "Reload", which activates the waiting
// worker (SKIP_WAITING) and reloads once it takes control. Registration is
// progressive enhancement — it never blocks or breaks the app.

import { useEffect } from "react";
import { toast } from "sonner";

export function ServiceWorkerManager() {
  useEffect(() => {
    if (process.env.NODE_ENV !== "production") return;
    if (typeof navigator === "undefined" || !("serviceWorker" in navigator)) return;

    let reloading = false;
    const onControllerChange = () => {
      if (reloading) {
        window.location.reload();
        return;
      }
      // First install: the worker just claimed this page. No reload needed.
    };

    const promptUpdate = (waiting: ServiceWorker) => {
      toast.info("A new version of WorkZen HR is ready.", {
        id: "sw-update",
        duration: Infinity,
        action: {
          label: "Reload",
          onClick: () => {
            reloading = true;
            waiting.postMessage({ type: "SKIP_WAITING" });
          },
        },
      });
    };

    const trackInstalling = (installing: ServiceWorker | null) => {
      if (!installing) return;
      installing.addEventListener("statechange", () => {
        if (installing.state === "installed" && navigator.serviceWorker.controller) {
          promptUpdate(installing);
        }
      });
    };

    navigator.serviceWorker.addEventListener("controllerchange", onControllerChange);

    void navigator.serviceWorker
      .register("/sw.js", { scope: "/" })
      .then((registration) => {
        if (registration.waiting && navigator.serviceWorker.controller) {
          promptUpdate(registration.waiting);
        }
        registration.addEventListener("updatefound", () => trackInstalling(registration.installing));
        // Check for a newer worker on every app load instead of waiting for
        // the browser's throttled background update check, so the update
        // prompt (and old-cache purge) shows up on the first visit after a
        // deploy that changed sw.js.
        void registration.update().catch(() => {});
      })
      .catch(() => {
        /* PWA is optional: registration failures leave the app unchanged. */
      });

    return () => {
      navigator.serviceWorker.removeEventListener("controllerchange", onControllerChange);
    };
  }, []);

  return null;
}
