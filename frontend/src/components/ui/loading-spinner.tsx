"use client";

import { Loader2 } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export function LoadingSpinner({
  className,
  size = 16,
  label,
}: {
  className?: string;
  size?: number;
  label?: string;
}) {
  const spinner = (
    <Loader2
      aria-hidden="true"
      className={cn("animate-spin motion-reduce:animate-none text-muted-foreground", className)}
      size={size}
    />
  );
  if (!label) return spinner;
  return (
    <span role="status" className="inline-flex items-center gap-2">
      {spinner}
      <span className="sr-only">{label}</span>
    </span>
  );
}
export default LoadingSpinner;