"use client";

import { Lock } from "lucide-react";
import { EmptyState, type EmptyStateHeadingLevel } from "./EmptyState";

// ---------- Restricted (no permission) ----------

export function RestrictedState({
  what = "view this module",
  headingLevel = 3,
}: {
  what?: string;
  headingLevel?: EmptyStateHeadingLevel;
}) {
  return (
    <EmptyState
      icon={Lock}
      headingLevel={headingLevel}
      title="You do not have access"
      description={`Your role does not grant permission to ${what}. Contact your workspace administrator if you believe this is a mistake.`}
    />
  );
}
