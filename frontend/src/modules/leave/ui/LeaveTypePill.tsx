"use client";

// Leave color tokens + leave type pill — moved verbatim from the old
// `components/tenant/people/leave-ui.tsx` (plan §6 split: the leave-domain
// rendering lands with the leave module; it is the tinted-pill variant, the
// leave module's `LeaveTypeChip` keeps the dot-in-border rendering).
// colorKey comes from LeaveTypeDTO/LeaveBalanceDTO.
import { cn } from "@/shared/utils/cn";

const LEAVE_HEX: Record<string, string> = {
  emerald: "#059669",
  teal: "#0d9488",
  rose: "#e11d48",
  zinc: "#71717a",
  // Must mirror LEAVE_COLOR_KEYS in ./leave-colors: the type editor offers
  // amber, so omitting it here painted amber types as zinc on dashboard/ESS.
  amber: "#d97706",
};

/** Hex used for progress bars / chart accents keyed by leave colorKey. */
export function leaveHex(colorKey: string | null | undefined): string {
  return LEAVE_HEX[colorKey ?? ""] ?? LEAVE_HEX.zinc;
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
      className={cn(
        "inline-flex max-w-40 items-center gap-1.5 truncate rounded-full border px-2 py-0.5 text-xs font-medium leading-none",
        className
      )}
      style={{ borderColor: `${hex}55`, backgroundColor: `${hex}14`, color: hex }}
      title={name}
    >
      <span className="h-1.5 w-1.5 shrink-0 rounded-full" style={{ backgroundColor: hex }} />
      <span className="truncate">{name}</span>
    </span>
  );
}
