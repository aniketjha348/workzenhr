import React from "react";
import { cn } from "../../utils/cn";
import { statusClass, statusLabel } from "../../utils/status";

export function StatusBadge({ status, label, className }: { status: string; label?: string; className?: string }) {
  return (
    <span className={cn("inline-flex items-center rounded-md px-2 py-0.5 text-xs font-medium ring-1 ring-inset", statusClass(status), className)}>
      {label || statusLabel(status)}
    </span>
  );
}
