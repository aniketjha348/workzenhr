"use client";

// Global PWA install banner (#67 follow-up), mounted once in AppRoot next to
// OfflineBanner. Chrome/Edge/Android get a real Install button backed by the
// captured beforeinstallprompt event; iOS Safari gets the Share → Add to Home
// Screen hint instead. Hidden in standalone mode and after a dismissal, which
// is remembered in localStorage.

import { useSyncExternalStore } from "react";
import { Download, Share2, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  dismissInstallPrompt,
  getInstallPromptState,
  getServerInstallPromptSnapshot,
  promptInstall,
  subscribeInstallPrompt,
} from "@/shared/pwa/install-prompt";

export function InstallPrompt() {
  const state = useSyncExternalStore(
    subscribeInstallPrompt,
    getInstallPromptState,
    getServerInstallPromptSnapshot,
  );
  if (state.kind === "hidden") return null;

  const native = state.kind === "native";

  return (
    <section
      role="region"
      aria-label="Install WorkZen HR"
      className="fixed inset-x-3 bottom-[calc(4.5rem+env(safe-area-inset-bottom))] z-(--layer-navigation) mx-auto flex max-w-md items-center gap-3 rounded-lg border bg-card p-3 shadow-pop lg:bottom-4"
    >
      <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-md bg-primary/10 text-primary-strong">
        {native ? (
          <Download className="h-4 w-4" aria-hidden="true" />
        ) : (
          <Share2 className="h-4 w-4" aria-hidden="true" />
        )}
      </span>
      <div className="min-w-0 flex-1">
        <p className="text-sm font-semibold">Install WorkZen HR</p>
        {native ? (
          <p className="mt-0.5 text-xs text-muted-foreground">
            Get the app on your device for one-tap access.
          </p>
        ) : (
          <p className="mt-0.5 text-xs text-muted-foreground">
            Tap Share, then &ldquo;Add to Home Screen&rdquo; to install.
          </p>
        )}
      </div>
      {native ? (
        <Button size="sm" onClick={() => void promptInstall()}>
          Install
        </Button>
      ) : (
        <Button size="sm" onClick={dismissInstallPrompt}>
          Got it
        </Button>
      )}
      <button
        type="button"
        onClick={dismissInstallPrompt}
        aria-label="Dismiss install prompt"
        className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-md text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11"
      >
        <X className="h-3.5 w-3.5" aria-hidden="true" />
      </button>
    </section>
  );
}
