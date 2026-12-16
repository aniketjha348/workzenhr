"use client";

import type { ReactNode } from "react";
import { Loader2 } from "lucide-react";
import { Button } from "@/components/ui/button";

// ---------- MutButton (async button with loading state) ----------

export function MutButton({
  loading,
  children,
  disabled,
  variant = "default",
  size,
  className,
  onClick,
  type = "button",
}: {
  loading?: boolean;
  children: ReactNode;
  disabled?: boolean;
  variant?: "default" | "destructive" | "outline" | "secondary" | "ghost" | "link";
  size?: "default" | "sm" | "lg" | "icon";
  className?: string;
  onClick?: React.MouseEventHandler<HTMLButtonElement>;
  type?: "button" | "submit";
}) {
  return (
    <Button type={type} variant={variant} size={size} className={className} disabled={disabled || loading} aria-busy={loading || undefined} onClick={onClick}>
      {loading && <Loader2 className="mr-1.5 h-4 w-4 animate-spin" aria-hidden />}
      {loading && <span className="sr-only">Loading…</span>}
      {children}
    </Button>
  );
}
