"use client";

// Leave color tokens + leave type pill — moved verbatim from the old
// `components/tenant/people/leave-ui.tsx` (plan §6 split: the leave-domain
// rendering lands with the leave module; it is the tinted-pill variant, the
// leave module's `LeaveTypeChip` keeps the dot-in-border rendering).
// colorKey comes from LeaveTypeDTO/LeaveBalanceDTO.
import { cn } from "@/shared/utils/cn";
import { leaveColor, leaveColorText } from "./leave-colors";

/** Hex used for progress bars / chart accents keyed by leave colorKey.
 * Delegates to the single hex source in ./leave-colors (Task F / L1) —
 * the former local copy had already drifted once (amber painted zinc). */
export function leaveHex(colorKey: string | null | undefined): string {
  return leaveColor(colorKey);
}

/** Small pill naming a leave type, tinted with its colorKey. */
export function LeaveTypePill({
  name,
  colorKey,
  className,
}: {
  name: string;
  colorKey?: string | null;
  className?: string;
}) {
  const hex = leaveHex(colorKey);
  return (
    <span
      data-leave-color={colorKey ?? "zinc"}
      className={cn(
        "leave-type-pill inline-flex max-w-40 items-center gap-1.5 truncate rounded-full border px-2 py-0.5 text-xs font-medium leading-none",
        className
      )}
      style={{ borderColor: `${hex}55`, backgroundColor: `${hex}14`, color: leaveColorText(colorKey) }}
      title={name}
    >
      <span className="h-1.5 w-1.5 shrink-0 rounded-full" style={{ backgroundColor: hex }} />
      <span className="truncate">{name}</span>
    </span>
  );
}
