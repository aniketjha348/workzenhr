"use client"
// Scroll-in reveal (CSS-only; no animation library) — moved from primitives.tsx.
import { useEffect, useRef, useState, type ReactNode } from "react"
import { cn } from "@/lib/utils"

// Fades content in with a slight rise the first time it enters the viewport.
// Supports `immediate` for above-the-fold hero/headings, respects prefers-reduced-motion,
// and degrades to visible when IntersectionObserver is unavailable.
export function Reveal({ children, className, delayMs = 0, immediate = false }: {
  children: ReactNode; className?: string; delayMs?: number; immediate?: boolean
}) {
  const ref = useRef<HTMLDivElement | null>(null)
  const [shown, setShown] = useState(immediate)

  useEffect(() => {
    if (immediate) return
    const el = ref.current
    if (!el) return
    const rect = el.getBoundingClientRect()
    if (rect.top <= window.innerHeight + 80 || typeof IntersectionObserver === "undefined") {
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
      { rootMargin: "0px 0px 80px 0px" },
    )
    io.observe(el)
    return () => io.disconnect()
  }, [immediate])

  return (
    <div
      ref={ref}
      className={cn(
        "transition-[opacity,translate] duration-500 ease-out motion-reduce:translate-y-0 motion-reduce:opacity-100 motion-reduce:transition-none",
        shown ? "translate-y-0 opacity-100" : "translate-y-2 opacity-0",
        className,
      )}
      style={!immediate && delayMs > 0 ? { transitionDelay: `${delayMs}ms` } : undefined}
    >
      {children}
    </div>
  )
}
