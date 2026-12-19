/**
 * Browser-safe scroll behaviour shared by navigation and in-page jumps.
 * When the user asks for reduced motion, programmatic scrolls are immediate.
 */
export function scrollBehaviorFor(reducedMotion: boolean): ScrollBehavior {
  return reducedMotion ? "auto" : "smooth";
}

export function preferredScrollBehavior(): ScrollBehavior {
  if (typeof window === "undefined") return "auto";
  try {
    return scrollBehaviorFor(
      typeof window.matchMedia === "function" &&
        window.matchMedia("(prefers-reduced-motion: reduce)").matches
    );
  } catch {
    // Conservative fallback when matchMedia is unavailable or throws.
    return "auto";
  }
}
