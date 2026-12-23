"use client";

// Global connectivity banner (#34): mounted once in AppRoot so it covers
// marketing, tenant and platform surfaces. Announced politely via aria-live
// so retries/reconnects are never silent. Auto-hides shortly after reconnect.

import { useSyncExternalStore } from "react";
import { Wifi, WifiOff } from "lucide-react";
import {
  getConnectivityState,
  getServerConnectivitySnapshot,
  subscribeConnectivity,
} from "@/shared/utils/connectivity";
import { cn } from "@/shared/utils/cn";

export function OfflineBanner() {
  const state = useSyncExternalStore(
    subscribeConnectivity,
    getConnectivityState,
    getServerConnectivitySnapshot,
  );
  if (state === "online") return null;
  const offline = state === "offline";
  return (
    <div
      role="status"
      aria-live="polite"
      data-connectivity={state}
      className={cn(
        // In normal flow above the app: a fixed top banner at the system layer
        // covered the sticky headers and their 44px controls while offline.
        "relative flex min-h-9 items-center justify-center gap-2 border-b px-3 py-1.5 text-center text-xs font-medium shadow-xs",
        offline
          ? "border-warning/30 bg-warning-subtle text-warning-foreground dark:text-warning"
          : "border-success/30 bg-success-subtle text-success",
      )}
    >
      {offline ? (
        <WifiOff className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
      ) : (
        <Wifi className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
      )}
      <span>
        {offline
          ? "You're offline — some actions may fail. We'll retry automatically."
          : "Back online — reconnected."}
      </span>
    </div>
  );
}
