"use client";

import { memo } from "react";
import { Badge } from "@/components/ui/badge";
import { statusLabel, statusStyle, statusTone } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";

const TONE_DOT: Record<string, string> = {
  success: "bg-success",
  warning: "bg-warning",
  info: "bg-info",
  danger: "bg-danger",
  neutral: "bg-muted-foreground",
};

// ---------- StatusBadge ----------

export const StatusBadge = memo(function StatusBadge({ value, className }: { value: string | null | undefined; className?: string }) {
  if (!value) return <span className="text-muted-foreground">—</span>;
  return (
    <Badge
      variant="outline"
      className={cn("gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-medium", statusStyle(value), className)}
    >
      <span
        aria-hidden="true"
        className={cn("inline-block h-1.5 w-1.5 shrink-0 rounded-full", TONE_DOT[statusTone(value)] ?? TONE_DOT.neutral)}
      />
      {statusLabel(value)}
    </Badge>
  );
});
