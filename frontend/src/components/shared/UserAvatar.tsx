"use client";

import { memo } from "react";
import { cn } from "@/shared/utils/cn";
import { initials } from "@/shared/utils/format";

// ---------- UserAvatar ----------

const AVATAR_PALETTE = [
  "bg-success-subtle text-success",
  "bg-info-subtle text-info",
  "bg-warning-subtle text-warning-foreground dark:text-warning",
  "bg-danger-subtle text-danger",
  "bg-neutral-subtle text-muted-foreground",
];

export const UserAvatar = memo(function UserAvatar({ name, className }: { name: string | null | undefined; className?: string }) {
  const label = (name ?? "").trim();
  const hash = Array.from(label || "?").reduce((acc, ch) => acc + ch.charCodeAt(0), 0);
  const palette = AVATAR_PALETTE[hash % AVATAR_PALETTE.length];
  return (
    <div aria-hidden="true" className={cn("flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-xs font-semibold", palette, className)}>
      {initials(label)}
    </div>
  );
});
