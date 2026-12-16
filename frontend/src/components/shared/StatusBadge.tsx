"use client";

import { memo } from "react";
import { Badge } from "@/components/ui/badge";
import { statusLabel, statusStyle } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";

// ---------- StatusBadge ----------

export const StatusBadge = memo(function StatusBadge({ value, className }: { value: string | null | undefined; className?: string }) {
  if (!value) return <span className="text-muted-foreground">—</span>;
  return (
    <Badge variant="outline" className={cn("font-medium", statusStyle(value), className)}>
      {statusLabel(value)}
    </Badge>
  );
});
