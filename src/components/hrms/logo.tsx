"use client"
// WorkZenHR brand system — shared across marketing, auth, platform and tenant surfaces.
// The mark is an ensō (zen circle) embracing a "W" (work): a calm ring around the work
// inside. The wordmark breaks the name into Work · Zen · HR with the "Zen" in brand emerald.
import { cn } from "@/lib/utils"

export function LogoMark({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 32 32" fill="none" aria-hidden="true" className={className}>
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
  )
}

export function Wordmark({ dark = false, className }: { dark?: boolean; className?: string }) {
  return (
    <span className={cn("text-[15px] font-semibold tracking-tight", dark ? "text-white" : "text-stone-900", className)}>
      Work<span className={dark ? "text-emerald-400" : "text-emerald-700"}>Zen</span>HR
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
}

export function WorkZenLogo({
  onClick,
  dark = false,
  showWordmark = true,
  tileClassName,
  className,
  ariaLabel = "WorkZenHR home",
}: WorkZenLogoProps) {
  const content = (
    <>
      <span className={cn("flex h-7 w-7 shrink-0 items-center justify-center rounded-[7px] bg-emerald-700 text-white", tileClassName)}>
        <LogoMark className="h-[18px] w-[18px]" />
      </span>
      {showWordmark && <Wordmark dark={dark} />}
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
