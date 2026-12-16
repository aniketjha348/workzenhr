"use client";

// Color dot primitive — shared UI indicator.
import { cn } from "@/shared/utils/cn";

export function ColorDot({ color, className }: { color: string; className?: string }) {
  return <span aria-hidden="true" className={cn("inline-block h-2 w-2 shrink-0 rounded-full", className)} style={{ backgroundColor: color }} />;
}
