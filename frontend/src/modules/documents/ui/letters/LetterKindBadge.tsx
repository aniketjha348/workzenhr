"use client";

// Letters — kind badge (split from `letters-bits.tsx`, plan §6).

import { Badge } from "@/components/ui/badge";
import { cn } from "@/shared/utils/cn";
import { KIND_META, kindLabel } from "./letter-constants";

export function LetterKindBadge({ kind }: { kind: string }) {
  return (
    <Badge
      variant="outline"
      className={cn(
        "font-medium",
        KIND_META[kind]?.className ??
          "bg-neutral-subtle text-neutral-foreground border-border dark:bg-neutral-subtle dark:text-neutral-foreground dark:border-border"
      )}
    >
      {kindLabel(kind)}
    </Badge>
  );
}
