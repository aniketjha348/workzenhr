"use client";

import { memo } from "react";
import { cn } from "@/shared/utils/cn";

// ---------- UserAvatar ----------

const AVATAR_PALETTE = [
  "bg-success-subtle text-success dark:bg-success-subtle dark:text-success",
  "bg-info-subtle text-info dark:bg-info-subtle dark:text-info",
  "bg-warning-subtle text-warning-foreground dark:bg-warning-subtle dark:text-warning",
  "bg-danger-subtle text-danger dark:bg-danger-subtle dark:text-danger",
  "bg-info-subtle text-info dark:bg-info-subtle dark:text-info",
  "bg-warning-subtle text-warning-foreground dark:bg-warning-subtle dark:text-warning",
];

export const UserAvatar = memo(function UserAvatar({ name, className }: { name: string | null | undefined; className?: string }) {
  const label = (name ?? "?").trim();
  const hash = Array.from(label).reduce((acc, ch) => acc + ch.charCodeAt(0), 0);
  const palette = AVATAR_PALETTE[hash % AVATAR_PALETTE.length];
  const text = label
    .split(/\s+/)
    .slice(0, 2)
    .map((w) => w[0]?.toUpperCase() ?? "")
    .join("");
  return (
    <div aria-hidden="true" className={cn("flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-xs font-semibold", palette, className)}>
      {text || "?"}
    </div>
  );
});
