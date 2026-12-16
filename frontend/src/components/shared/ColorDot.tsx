"use client";

// Color dot primitive — moved verbatim from the old
// `components/tenant/timemoney/bits.tsx` (plan §6 split: the generic dot
// is shared UI, the attendance badges went to the attendance module).
import { cn } from "@/shared/utils/cn";

export function ColorDot({ color, className }: { color: string; className?: string }) {
  return <span className={cn("inline-block h-2 w-2 shrink-0 rounded-full", className)} style={{ backgroundColor: color }} />;
}
