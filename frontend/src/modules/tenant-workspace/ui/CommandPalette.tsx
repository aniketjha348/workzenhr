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
import { lazy, Suspense, useEffect, useState } from "react";
import { Search } from "lucide-react";
import { useCommandPaletteStore } from "@/modules/tenant-workspace/services/command-palette-store.client";
import { cn } from "@/shared/utils/cn";

const CommandPaletteBody = lazy(() =>
  import("@/modules/tenant-workspace/ui/CommandPaletteBody").then((m) => ({ default: m.CommandPaletteBody })),
);

/**
 * Topbar trigger: ERP-style muted "Search..." pill on desktop, compact
 * icon-only button on mobile. Opens the global command palette.
 */
export function CommandPaletteTrigger({ className }: { className?: string }) {
  const setOpen = useCommandPaletteStore((s) => s.setOpen);

  return (
    <button
      type="button"
      onClick={() => setOpen(true)}
      aria-label="Search workspace"
      aria-keyshortcuts="Control+K Meta+K"
      className={cn(
        "flex h-9 items-center gap-2 rounded-lg px-2 text-sm text-muted-foreground outline-none transition-colors duration-(--motion-duration-fast) hover:bg-muted hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 max-sm:justify-center max-sm:px-0",
        "md:w-48 md:justify-start md:bg-muted md:px-3 md:hover:bg-muted/80",
        className
      )}
    >
      <Search className="h-4 w-4 shrink-0" aria-hidden="true" />
      <span className="hidden truncate md:inline">Search...</span>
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
