"use client";

import type { ComponentProps } from "react";
import { Button } from "@/components/ui/button";

// ---------- MutButton (async button delegating to Button loading) ----------

export type MutButtonProps = Omit<ComponentProps<typeof Button>, "asChild">;

export function MutButton({
  loading,
  children,
  variant = "default",
  type = "button",
  ...props
}: MutButtonProps) {
  return (
    <Button type={type} variant={variant} loading={loading} {...props}>
      {children}
    </Button>
  );
}
