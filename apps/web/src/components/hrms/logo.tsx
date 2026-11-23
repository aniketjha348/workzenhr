"use client"
// WorkZen HR brand system — shared across marketing, auth, platform and tenant surfaces.
// The mark is an ensō (zen circle) embracing a "W" (work): a calm ring around the work
// inside. The wordmark breaks the name into WorkZen with HR in muted foreground.
import { cn } from "@/lib/utils"

export function LogoMark({
  className,
  ring = true,
}: {
  className?: string
  ring?: boolean
}) {
  return (
    <div
      className={cn(
        "relative flex h-7 w-7 shrink-0 items-center justify-center overflow-hidden rounded-[26%] bg-emerald-700 text-white shadow-sm",
        ring && "ring-1 ring-black/10 dark:ring-white/15",
        className
      )}
    >
      <img
        src="/brand/logo-mark.png"
        alt=""
        aria-hidden="true"
        decoding="async"
        className="absolute inset-0 h-full w-full object-cover"
        onError={(e) => {
          // If image fails, fallback to SVG
          e.currentTarget.style.display = "none"
        }}
      />
      <svg viewBox="0 0 32 32" fill="none" aria-hidden="true" className="relative h-[18px] w-[18px]">
        {/* ensō — the open zen circle */}
        <circle
          cx="16" cy="16" r="10.5"
          stroke="currentColor" strokeWidth="2.6" strokeLinecap="round"
          strokeDasharray="61 5" transform="rotate(-40 16 16)"
        />
        {/* W — the work inside the calm */}
        <path
          d="M11.5 19.5L13.7 13.5L16 18.7L18.3 13.5L20.5 19.5"
          stroke="currentColor" strokeWidth="2.3" strokeLinecap="round" strokeLinejoin="round"
        />
        {/* the spark in the opening */}
        <circle cx="22.2" cy="7.5" r="1.5" fill="currentColor" />
      </svg>
    </div>
  )
}

export function Wordmark({
  dark = false,
  className,
  size = "md",
}: {
  dark?: boolean
  className?: string
  size?: "sm" | "md" | "lg"
}) {
  const sizeClass = size === "sm" ? "text-sm" : size === "lg" ? "text-xl" : "text-base"
  return (
    <span className={cn("font-semibold tracking-tight", sizeClass, dark ? "text-white" : "text-stone-900 dark:text-white", className)}>
      WorkZen <span className={dark ? "font-normal text-emerald-400" : "font-normal text-muted-foreground"}>HR</span>
    </span>
  )
}

interface WorkZenLogoProps {
  onClick?: () => void
  dark?: boolean
  showWordmark?: boolean
  tileClassName?: string
  className?: string
  ariaLabel?: string
  size?: "sm" | "md" | "lg"
}

export function WorkZenLogo({
  onClick,
  dark = false,
  showWordmark = true,
  tileClassName,
  className,
  ariaLabel = "WorkZen HR home",
  size = "md",
}: WorkZenLogoProps) {
  const markSize = size === "sm" ? "h-6 w-6" : size === "lg" ? "h-9 w-9" : "h-7 w-7"
  const content = (
    <>
      <LogoMark className={cn(markSize, tileClassName)} />
      {showWordmark && <Wordmark dark={dark} size={size} />}
    </>
  )
  if (onClick) {
    return (
      <button
        type="button"
        onClick={onClick}
        aria-label={ariaLabel}
        className={cn("flex items-center gap-2.5 rounded-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600", className)}
      >
        {content}
      </button>
    )
  }
  return <div className={cn("flex items-center gap-2.5", className)}>{content}</div>
}
