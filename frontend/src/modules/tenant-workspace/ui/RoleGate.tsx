"use client";

// Wraps a module page: shows a restricted state when the permission is missing.
import { hasPerm } from "@/shared/permissions/permissions";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { RestrictedState } from "@/components/shared/RestrictedState";
import type { ReactNode } from "react";

export function RoleGate({ perm, what, children }: { perm: string; what?: string; children: ReactNode }) {
  const session = useTenantSession();
  const permissions = session?.permissions ?? [];
  if (!hasPerm(permissions, perm)) return <RestrictedState what={what} />;
  return <>{children}</>;
}
