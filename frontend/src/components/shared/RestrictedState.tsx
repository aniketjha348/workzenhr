"use client";

import { Lock } from "lucide-react";
import { EmptyState } from "./EmptyState";

// ---------- Restricted (no permission) ----------

export function RestrictedState({ what = "this module" }: { what?: string }) {
  return (
    <EmptyState
      icon={Lock}
      title="You do not have access"
      description={`Your role does not grant permission to ${what}. Contact your workspace administrator if you believe this is a mistake.`}
    />
  );
}
