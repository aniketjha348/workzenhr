"use client";

import { memo } from "react";
import { Button } from "@/components/ui/button";
import { EmptyState } from "./EmptyState";
import { resolveErrorCopy } from "@/shared/utils/error-copy";

// ---------- InlineErrorMessage ----------

export const InlineErrorMessage = memo(function InlineErrorMessage({
  message,
  error,
  onRetry,
}: {
  message: string;
  /** The underlying query/API error, when available, for network vs server copy. */
  error?: unknown;
  onRetry?: () => void;
}) {
  const copy = resolveErrorCopy({
    error,
    message,
    defaultTitle: "Something went wrong",
    defaultDescription: "Try again in a moment.",
  });
  return (
    <div role="alert">
      <EmptyState
        live="off"
        title={copy.title}
        description={copy.description}
        action={onRetry && <Button type="button" variant="outline" onClick={onRetry}>Try again</Button>}
      />
    </div>
  );
});
