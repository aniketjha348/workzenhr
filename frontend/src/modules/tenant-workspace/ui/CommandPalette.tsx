"use client";

// WorkZen HR — global command palette (Ctrl/Cmd+K), Linear/Stripe-style.
// Mounted once by the tenant shell (tenant-app.tsx); the topbar renders
// <CommandPaletteTrigger />.
//
// The palette BODY (cmdk + its nested Radix Dialog, ~27KB compressed) is
// React.lazy()-loaded on first open so the tenant shell never pays for
// it unless the user actually searches. This wrapper stays light: the
// shared zustand store, the trigger button, and the global shortcut
// listener (which must work before the body chunk loads).
import { lazy, Suspense, useEffect, useState, useSyncExternalStore } from "react";
import { Search } from "lucide-react";
import { useCommandPaletteStore } from "@/modules/tenant-workspace/services/command-palette-store.client";
import { cn } from "@/shared/utils/cn";

const CommandPaletteBody = lazy(() =>
  import("@/modules/tenant-workspace/ui/CommandPaletteBody").then((m) => ({ default: m.CommandPaletteBody })),
);

const subscribeNoop = () => () => {};

/** Platform-correct shortcut label: ⌘K on Apple platforms, Ctrl K elsewhere. */
function useShortcutLabel() {
  return useSyncExternalStore(
    subscribeNoop,
    () => (/mac|iphone|ipad|ipod/i.test(navigator.userAgent) ? "⌘K" : "Ctrl K"),
    () => "⌘K"
  );
}

/**
 * Topbar trigger: bordered "Search…" box with a ⌘K chip on desktop,
 * compact icon-only button on mobile.
 */
export function CommandPaletteTrigger({ className }: { className?: string }) {
  const setOpen = useCommandPaletteStore((s) => s.setOpen);
  const modKey = useShortcutLabel();

  return (
    <button
      type="button"
      onClick={() => setOpen(true)}
      aria-keyshortcuts="Control+K Meta+K"
      className={cn(
        "flex h-9 items-center gap-2 rounded-md p-2 text-sm text-muted-foreground outline-none transition-colors duration-(--motion-duration-fast) hover:bg-accent hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11",
        "sm:w-64 sm:justify-start sm:border sm:border-input sm:bg-background sm:px-3 sm:shadow-2xs sm:hover:border-primary/30 sm:hover:bg-accent/60",
        className
      )}
    >
      <Search className="h-4 w-4 shrink-0" aria-hidden="true" />
      <span className="sr-only sm:hidden">Search workspace</span>
      <span className="hidden truncate sm:inline">Search people, payroll…</span>
      <kbd className="ml-auto hidden shrink-0 rounded border border-border/80 bg-muted/60 px-1.5 py-0.5 font-mono text-2xs font-medium text-muted-foreground shadow-2xs sm:inline-block">
        {modKey}
      </kbd>
    </button>
  );
}

export function CommandPalette() {
  const open = useCommandPaletteStore((s) => s.open);
  const toggle = useCommandPaletteStore((s) => s.toggle);
  const [activated, setActivated] = useState(false);

  // First open mounts (and lazy-loads) the body; it then stays mounted
  // so search state survives close/reopen, exactly as before.
  // Render-phase prev-key adjustment (React docs pattern, cf. employees.tsx):
  // on the closed→open transition, flip `activated` during render so the
  // body mounts in the same committed render; on close only `prevOpen`
  // updates, leaving `activated` true. prevOpen starts false (never opened),
  // matching the old effect's mount behavior.
  const [prevOpen, setPrevOpen] = useState(false);
  if (open !== prevOpen) {
    setPrevOpen(open);
    if (open) setActivated(true);
  }

  // Single global shortcut listener: Ctrl+K / Cmd+K toggles the palette
  // (works while typing in inputs; preventDefault stops browser conflicts).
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
      <CommandPaletteBody />
    </Suspense>
  );
}
