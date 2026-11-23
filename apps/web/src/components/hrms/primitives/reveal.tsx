"use client"
// Scroll-in reveal (CSS-only; no animation library) — moved from primitives.tsx.
import { useEffect, useRef, useState, type ReactNode } from "react"
import { cn } from "@/lib/utils"

// Fades content in with a slight rise the first time it enters the viewport.
// Respects prefers-reduced-motion (renders immediately, no transition) and
// degrades to visible when IntersectionObserver is unavailable.
export function Reveal({ children, className, delayMs = 0 }: { children: ReactNode; className?: string; delayMs?: number }) {
  const ref = useRef<HTMLDivElement | null>(null)
  const [shown, setShown] = useState(false)

  useEffect(() => {
    const el = ref.current
    if (!el) return
    // Ancient browsers without IntersectionObserver: reveal directly (DOM write,
    // no setState — avoids the effect-setState cascading-render lint rule).
    if (typeof IntersectionObserver === "undefined") {
      el.style.opacity = "1"
      el.style.translate = "none"
      return
    }
    const io = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) {
          setShown(true)
          io.disconnect()
        }
      },
      { rootMargin: "0px 0px -8% 0px" },
    )
    io.observe(el)
    return () => io.disconnect()
  }, [])

  // prefers-reduced-motion is handled purely in CSS (instant + fully visible).
  return (
    <div
      ref={ref}
      className={cn(
        "transition-[opacity,translate] duration-500 ease-out motion-reduce:translate-y-0 motion-reduce:opacity-100 motion-reduce:transition-none",
        shown ? "translate-y-0 opacity-100" : "translate-y-2 opacity-0",
        className,
      )}
      style={delayMs > 0 ? { transitionDelay: `${delayMs}ms` } : undefined}
    >
      {children}
    </div>
  )
}
