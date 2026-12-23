"use client";

import { motion, useReducedMotion } from "framer-motion";
import type { ReactNode } from "react";

import { cn } from "@/shared/utils/cn";

// ---------- Motion ----------
//
// The app's shared entrance-animation layer (ported from the erp-ui-kit's
// PageTransition/FadeIn/StaggerContainer pattern, adapted to WorkZen's
// hash-free history router and token-based motion scale).
//
// Rules:
// - Every animation honours prefers-reduced-motion: framer's
//   useReducedMotion() collapses the transition to 0s, so content appears
//   immediately with no movement (WCAG 2.3.3).
// - Durations/easing come from the --motion-* tokens in tokens.css, so the
//   whole app moves on one scale.
// - These are pure decoration: no layout shift, no focus trapping, no
//   content gated behind animation (reduced-motion users see everything).

const EASE = [0.2, 0, 0, 1] as const;
// JS mirrors of --motion-duration-* (CSS vars cannot be read synchronously
// during render). Keep in sync with tokens.css.
const MOTION_SLOW = 0.24;

function useMotionDuration(seconds: number) {
  const reduced = useReducedMotion();
  return reduced ? { duration: 0 } : { duration: seconds, ease: EASE };
}

/** Fade + slight rise on mount. Use for page/section entrances. */
export function FadeIn({
  children,
  delay = 0,
  duration = MOTION_SLOW,
  y = 8,
  className,
}: {
  children: ReactNode;
  delay?: number;
  duration?: number;
  /** Initial upward offset in px (0 = pure fade). */
  y?: number;
  className?: string;
}) {
  const transition = useMotionDuration(duration);
  const reduced = useReducedMotion();
  return (
    <motion.div
      initial={reduced ? false : { opacity: 0, y }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ ...transition, delay: reduced ? 0 : delay }}
      className={cn(className)}
    >
      {children}
    </motion.div>
  );
}

/**
 * Re-mounts and fades its children whenever `dep` changes (pass the current
 * route path). Cheap page-transition feel without unmounting stateful
 * children: the wrapper re-keys, children mount fresh with the entrance.
 */
export function RouteFade({ dep, children, className }: { dep: string; children: ReactNode; className?: string }) {
  return (
    <FadeIn key={dep} y={6} duration={MOTION_SLOW} className={className}>
      {children}
    </FadeIn>
  );
}

/** Container that staggers its direct <StaggerItem> children. */
export function StaggerContainer({
  children,
  staggerDelay = 0.06,
  className,
}: {
  children: ReactNode;
  staggerDelay?: number;
  className?: string;
}) {
  const reduced = useReducedMotion();
  return (
    <motion.div
      initial="hidden"
      animate="visible"
      variants={{
        hidden: {},
        visible: { transition: reduced ? { staggerChildren: 0 } : { staggerChildren: staggerDelay } },
      }}
      className={cn(className)}
    >
      {children}
    </motion.div>
  );
}

/** Staggered child: fade + rise. Pair inside <StaggerContainer>. */
export function StaggerItem({ children, className }: { children: ReactNode; className?: string }) {
  const reduced = useReducedMotion();
  return (
    <motion.div
      variants={{
        hidden: reduced ? { opacity: 1 } : { opacity: 0, y: 10 },
        visible: { opacity: 1, y: 0, transition: { duration: reduced ? 0 : MOTION_SLOW, ease: EASE } },
      }}
      className={cn(className)}
    >
      {children}
    </motion.div>
  );
}