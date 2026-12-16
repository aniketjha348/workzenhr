// WorkZen HR — brand mark.
// A rounded square carrying a "W" monogram with a zen arc sweeping above it.
import { cn } from "@/shared/utils/cn";

export function LogoMark({ className }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 32 32"
      fill="none"
      aria-hidden="true"
      focusable="false"
      className={cn("h-7 w-7 shrink-0", className)}
    >
      <rect width="32" height="32" rx="9" fill="var(--primary, #0b6b50)" className="fill-primary" />
      <path
        d="M9.4 9.2V21.4L16 14.6l6.6 6.8V9.2"
        stroke="var(--primary-foreground, #ffffff)"
        className="stroke-primary-foreground"
        strokeWidth="2.4"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path
        d="M9.6 8.5C13 5.9 19 5.9 22.4 8.5"
        stroke="var(--primary-foreground, #ffffff)"
        strokeOpacity="0.5"
        className="stroke-primary-foreground/50"
        strokeWidth="1.5"
        strokeLinecap="round"
      />
    </svg>
  );
}

export function Logo({
  name = "WorkZen",
  className,
  markClassName,
  wordmarkClassName,
}: {
  name?: string;
  className?: string;
  markClassName?: string;
  wordmarkClassName?: string;
}) {
  return (
    <span className={cn("inline-flex items-center gap-2.5", className)}>
      <LogoMark className={markClassName} />
      <span className={cn("text-lg font-semibold tracking-tight", wordmarkClassName)}>{name}</span>
    </span>
  );
}
