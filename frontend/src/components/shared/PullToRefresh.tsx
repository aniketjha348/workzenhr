"use client";

// Touch pull-to-refresh wrapper for the workspace content area.
//
// Starts only when the page is scrolled to the very top and a single finger
// pulls down; the distance is resisted (half speed, capped) and releasing
// past the threshold awaits `onRefresh`, showing a "Refreshing…" indicator
// until it settles. Mouse/keyboard users are unaffected — every page already
// has its own refresh/retry controls.

import { useRef, useState, type ReactNode } from "react";
import { Loader2, RefreshCw } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export const PULL_THRESHOLD = 64;
export const MAX_PULL = 96;

/** Resisted pull distance for a finger movement; exported for tests. */
export function resistPull(deltaY: number): number {
  if (!Number.isFinite(deltaY) || deltaY <= 0) return 0;
  return Math.min(MAX_PULL, Math.round(deltaY * 0.5));
}

interface TouchPoint {
  clientY: number;
}

interface TouchLikeEvent {
  touches: ArrayLike<TouchPoint>;
}

export function PullToRefresh({
  onRefresh,
  children,
  disabled = false,
  className,
}: {
  onRefresh: () => Promise<unknown> | unknown;
  children: ReactNode;
  disabled?: boolean;
  className?: string;
}) {
  const [pull, setPull] = useState(0);
  const [refreshing, setRefreshing] = useState(false);
  const startYRef = useRef<number | null>(null);
  const pullingRef = useRef(false);
  const pullRef = useRef(0);

  function reset() {
    pullingRef.current = false;
    startYRef.current = null;
    pullRef.current = 0;
    setPull(0);
  }

  function handleTouchStart(event: TouchLikeEvent) {
    if (disabled || refreshing) return;
    if (event.touches.length !== 1) return;
    if (typeof window !== "undefined" && window.scrollY > 0) return;
    startYRef.current = event.touches[0].clientY;
    pullingRef.current = true;
    pullRef.current = 0;
    setPull(0);
  }

  function handleTouchMove(event: TouchLikeEvent) {
    if (!pullingRef.current || startYRef.current === null || event.touches.length !== 1) return;
    const distance = resistPull(event.touches[0].clientY - startYRef.current);
    pullRef.current = distance;
    setPull(distance);
  }

  function handleTouchEnd() {
    if (!pullingRef.current) return;
    const distance = pullRef.current;
    pullingRef.current = false;
    startYRef.current = null;
    if (distance < PULL_THRESHOLD) {
      pullRef.current = 0;
      setPull(0);
      return;
    }
    pullRef.current = PULL_THRESHOLD;
    setPull(PULL_THRESHOLD);
    setRefreshing(true);
    void (async () => {
      try {
        await onRefresh();
      } catch {
        // A failed refresh leaves current data in place; the page owns its error UI.
      } finally {
        setRefreshing(false);
        pullRef.current = 0;
        setPull(0);
      }
    })();
  }

  const armed = pull >= PULL_THRESHOLD;
  const indicatorHeight = refreshing ? 44 : pull;
  const label = refreshing ? "Refreshing…" : armed ? "Release to refresh" : "Pull to refresh";

  return (
    <div
      className={cn("overscroll-y-contain", className)}
      onTouchStart={handleTouchStart}
      onTouchMove={handleTouchMove}
      onTouchEnd={handleTouchEnd}
      onTouchCancel={reset}
    >
      <div
        style={{ height: indicatorHeight }}
        className={cn(
          "flex items-center justify-center overflow-hidden text-xs text-muted-foreground",
          !refreshing && "transition-[height] duration-150 motion-reduce:transition-none",
        )}
        aria-hidden={indicatorHeight === 0}
      >
        {indicatorHeight > 0 && (
          <span
            role="status"
            aria-live="polite"
            className="inline-flex items-center gap-2 font-medium"
          >
            {refreshing ? (
              <Loader2 className="h-4 w-4 animate-spin motion-reduce:animate-none" aria-hidden="true" />
            ) : (
              <RefreshCw
                className="h-4 w-4 transition-transform motion-reduce:transition-none"
                style={{ transform: `rotate(${Math.min(180, Math.round((pull / PULL_THRESHOLD) * 180))}deg)` }}
                aria-hidden="true"
              />
            )}
            {label}
          </span>
        )}
      </div>
      {children}
    </div>
  );
}
