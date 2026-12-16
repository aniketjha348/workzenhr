"use client";

import { memo, useEffect } from "react";
import { Button } from "@/components/ui/button";
import { EmptyState } from "./EmptyState";

// ---------- InlineErrorMessage ----------

export const InlineErrorMessage = memo(function InlineErrorMessage({ message, onRetry }: { message: string; onRetry?: () => void }) {
  useEffect(() => {
    console.error("[ui] load failed:", message);
  }, [message]);
  return (
    <div role="alert">
      <EmptyState
        live="off"
        title="Something went wrong"
        description={message}
        action={onRetry && <Button variant="outline" onClick={onRetry}>Try again</Button>}
      />
    </div>
  );
});
