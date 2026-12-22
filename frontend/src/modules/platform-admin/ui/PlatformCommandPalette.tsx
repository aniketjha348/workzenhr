"use client";

import { lazy, Suspense, useEffect, useState, useSyncExternalStore } from "react";
import { Search } from "lucide-react";
import { usePlatformCommandPaletteStore } from "@/modules/platform-admin/services/command-palette-store.client";
import { cn } from "@/shared/utils/cn";

const PlatformCommandPaletteBody = lazy(() =>
  import("@/modules/platform-admin/ui/PlatformCommandPaletteBody").then((m) => ({
    default: m.PlatformCommandPaletteBody,
  })),
);

const subscribeNoop = () => () => {};

function useShortcutLabel() {
  return useSyncExternalStore(
    subscribeNoop,
    () => (/mac|iphone|ipad|ipod/i.test(navigator.userAgent) ? "⌘K" : "Ctrl K"),
    () => "⌘K",
  );
}

export function PlatformCommandPaletteTrigger({ className }: { className?: string }) {
  const setOpen = usePlatformCommandPaletteStore((s) => s.setOpen);
  const modKey = useShortcutLabel();

  return (
    <button
      type="button"
      onClick={() => setOpen(true)}
      aria-label={`Search platform, ${modKey}`}
      aria-keyshortcuts="Control+K Meta+K"
      className={cn(
        "flex h-9 items-center gap-2 rounded-md p-2 text-sm text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 max-sm:justify-center max-sm:p-0",
        "sm:w-56 sm:justify-start sm:border sm:border-input sm:bg-background sm:px-3",
        className,
      )}
    >
      <Search className="h-[18px] w-[18px] shrink-0 sm:h-4 sm:w-4" aria-hidden="true" />
      <span className="hidden truncate sm:inline">Search platform…</span>
      <kbd className="ml-auto hidden shrink-0 rounded border bg-muted/60 px-1.5 py-0.5 font-mono text-2xs font-medium text-muted-foreground sm:inline-block">
        {modKey}
      </kbd>
    </button>
  );
}

export function PlatformCommandPalette() {
  const open = usePlatformCommandPaletteStore((s) => s.open);
  const toggle = usePlatformCommandPaletteStore((s) => s.toggle);
  const [activated, setActivated] = useState(false);

  const [prevOpen, setPrevOpen] = useState(false);
  if (open !== prevOpen) {
    setPrevOpen(open);
    if (open) setActivated(true);
  }

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key.toLowerCase() !== "k" || !(e.metaKey || e.ctrlKey) || e.altKey || e.shiftKey) return;
      e.preventDefault();
      toggle();
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [toggle]);

  if (!activated) return null;
  return (
    <Suspense fallback={null}>
      <PlatformCommandPaletteBody />
    </Suspense>
  );
}
