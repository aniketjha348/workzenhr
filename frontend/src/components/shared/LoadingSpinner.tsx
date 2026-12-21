"use client";

// ERP LoadingSpinner & PageLoader (ported from @erp/common ui/LoadingSpinner)
// rebuilt on WorkZen semantic tokens and reduced-motion friendly utilities.

import { cn } from "@/shared/utils/cn";

export interface LoadingSpinnerProps {
  size?: "sm" | "md" | "lg" | "xl";
  color?: "primary" | "white" | "current";
  className?: string;
}

const SIZE_CLASSES: Record<NonNullable<LoadingSpinnerProps["size"]>, string> = {
  sm: "h-4 w-4",
  md: "h-6 w-6",
  lg: "h-8 w-8",
  xl: "h-12 w-12",
};

const COLOR_CLASSES: Record<NonNullable<LoadingSpinnerProps["color"]>, string> = {
  primary: "text-primary",
  white: "text-white",
  current: "text-current",
};

export function LoadingSpinner({
  size = "md",
  color = "primary",
  className,
}: LoadingSpinnerProps) {
  return (
    <svg
      className={cn(
        "animate-spin motion-reduce:animate-none",
        SIZE_CLASSES[size],
        COLOR_CLASSES[color],
        className,
      )}
      xmlns="http://www.w3.org/2000/svg"
      fill="none"
      viewBox="0 0 24 24"
      role="status"
      aria-label="Loading"
    >
      <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
      <path
        className="opacity-75"
        fill="currentColor"
        d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z"
      />
    </svg>
  );
}

export function PageLoader({
  message = "Loading...",
  className,
}: {
  message?: string;
  className?: string;
}) {
  return (
    <div
      role="status"
      aria-live="polite"
      className={cn("flex min-h-[60vh] flex-col items-center justify-center bg-background px-6", className)}
    >
      <LoadingSpinner size="xl" />
      <p className="mt-4 text-sm font-medium text-muted-foreground">{message}</p>
    </div>
  );
}
