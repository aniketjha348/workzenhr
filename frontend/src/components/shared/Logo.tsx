// WorkZen HR — brand mark.
// Squircle badge with a dynamic brand-gradient depth sheen, an upright
// geometric "W" monogram, and a minimal zen balance dot above the centre peak.
import { useId } from "react";
import { cn } from "@/shared/utils/cn";

export function LogoMark({ className }: { className?: string }) {
  const gradId = useId();
  return (
    <svg
      viewBox="0 0 32 32"
      fill="none"
      aria-hidden="true"
      focusable="false"
      className={cn("h-8 w-8 shrink-0", className)}
    >
      <defs>
        <linearGradient id={gradId} x1="0" y1="0" x2="32" y2="32" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#ffffff" stopOpacity="0.24" />
          <stop offset="48%" stopColor="#ffffff" stopOpacity="0" />
          <stop offset="100%" stopColor="#0f172a" stopOpacity="0.26" />
        </linearGradient>
      </defs>
      <rect width="32" height="32" rx="9" fill="var(--primary)" className="fill-primary" />
      <rect width="32" height="32" rx="9" fill={`url(#${gradId})`} />
      <rect
        x="0.75"
        y="0.75"
        width="30.5"
        height="30.5"
        rx="8.25"
        stroke="#ffffff"
        strokeOpacity="0.18"
        strokeWidth="1.5"
      />
      <circle cx="16" cy="8.6" r="1.65" fill="var(--primary-foreground)" fillOpacity="0.92" />
      <path
        d="M7.2 11.2L11.2 22.4L16 14L20.8 22.4L24.8 11.2"
        stroke="var(--primary-foreground)"
        className="stroke-primary-foreground"
        strokeWidth="2.8"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

export function Logo({
  name = "WorkZen",
  showHrBadge = false,
  className,
  markClassName,
  wordmarkClassName,
}: {
  name?: string;
  showHrBadge?: boolean;
  className?: string;
  markClassName?: string;
  wordmarkClassName?: string;
}) {
  return (
    <span className={cn("inline-flex items-center gap-2.5", className)}>
      <LogoMark className={markClassName} />
      <span className={cn("inline-flex items-baseline gap-1 text-lg font-bold tracking-tight text-foreground", wordmarkClassName)}>
        <span>{name}</span>
        {showHrBadge && (
          <span className="text-xs font-extrabold uppercase tracking-wider text-primary-strong">HR</span>
        )}
      </span>
    </span>
  );
}
