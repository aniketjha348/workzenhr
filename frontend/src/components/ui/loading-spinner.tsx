"use client";

import { Loader2 } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export function LoadingSpinner({ className, size = 16 }: { className?: string; size?: number }) {
  return <Loader2 aria-hidden="true" className={cn("animate-spin text-muted-foreground", className)} size={size} />;
}
export default LoadingSpinner;