"use client";

// Leave type chip: colored dot + type name. Canonical leave-module copy
// (plan §6) — extracted verbatim from
// `components/tenant/timemoney/bits.tsx`, the copy the leave tabs used
// (the duplicate in `tenant/people/leave-ui.tsx`, used by dashboard/ESS,
// is a different tinted-pill rendering and stays with those unmoved
// consumers until their waves; consolidation of the two renderings is
// the W11 bits-split decision).
import { cn } from "@/shared/utils/cn";
import { ColorDot } from "@/components/shared/ColorDot";
import { leaveColor } from "./leave-colors";

export function LeaveTypeChip({ name, colorKey, className }: { name: string; colorKey?: string | null; className?: string }) {
  return (
    <span className={cn("inline-flex items-center gap-1.5 rounded-md border bg-card px-2 py-0.5 text-xs font-medium", className)}>
      <ColorDot color={leaveColor(colorKey)} />
      {name}
    </span>
  );
}
