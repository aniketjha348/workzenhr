"use client";

// Ticket status badge. Split from `helpdesk-bits.tsx` per plan section 6 (Wave 4).
import { StatusBadge } from "@/components/shared/StatusBadge";

// RESOLVED has no token in STATUS_STYLES (lib/format) — the shared badge
// falls back to zinc, so pass an emerald treatment through className.
const RESOLVED_CLASSES =
  "bg-success-subtle text-success border-success/25";

export function TicketStatusBadge({ value }: { value: string }) {
  return <StatusBadge value={value} className={value === "RESOLVED" ? RESOLVED_CLASSES : undefined} />;
}
