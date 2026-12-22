"use client";

import { ErrorFallback } from "@/components/shared/ErrorPages";

export default function Error({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  return <ErrorFallback message={error.message} reference={error.digest} onRetry={reset} />;
}
