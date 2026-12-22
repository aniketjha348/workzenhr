"use client";

import { memo, useEffect, useState } from "react";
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

export const UserAvatar = memo(function UserAvatar({
  name,
  src,
  className,
}: {
  name: string | null | undefined;
  src?: string | null;
  className?: string;
}) {
  const [broken, setBroken] = useState(false);
  useEffect(() => {
    setBroken(false);
  }, [src]);

  const label = (name ?? "").trim();
  const hash = Array.from(label || "?").reduce((acc, ch) => acc + ch.charCodeAt(0), 0);
  const palette = AVATAR_PALETTE[hash % AVATAR_PALETTE.length];

  if (src && !broken) {
    return (
      <img
        src={src}
        alt={label ? `${label} photo` : "Profile photo"}
        onError={() => setBroken(true)}
        className={cn("h-7.5 w-7.5 shrink-0 rounded-full object-cover ring-1 ring-border/50", className)}
      />
    );
  }

  return (
    <div aria-hidden="true" className={cn("flex h-7.5 w-7.5 shrink-0 items-center justify-center rounded-full text-[11px] font-semibold", palette, className)}>
      {initials(label)}
    </div>
  );
});
