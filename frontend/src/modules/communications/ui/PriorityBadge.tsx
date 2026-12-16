"use client";

// Ticket priority badge. Split from `helpdesk-bits.tsx` per plan section 6 (Wave 4).
import { statusLabel } from "@/shared/utils/format";
import { Badge } from "@/components/ui/badge";

const PRIORITY_CLASSES: Record<string, string> = {
  LOW: "bg-neutral-subtle text-muted-foreground border-border dark:bg-neutral-subtle dark:text-neutral-foreground dark:border-border",
  NORMAL: "bg-info-subtle text-info border-info/25",
  HIGH: "bg-danger-subtle text-danger border-danger/25",
};

export function PriorityBadge({ value }: { value: string }) {
  return (
    <Badge variant="outline" className={PRIORITY_CLASSES[value] ?? PRIORITY_CLASSES.NORMAL}>
      {statusLabel(value)}
    </Badge>
  );
}
