import React from "react";
import { AlertTriangle, Inbox, Loader2 } from "lucide-react";
import { cn } from "../../utils/cn";
import { Button } from "./Button";

export function EmptyState({
  title,
  description,
  action,
  icon,
  className,
}: {
  title: string;
  description?: string;
  action?: React.ReactNode;
  icon?: React.ReactNode;
  className?: string;
}) {
  return (
    <div className={cn("flex flex-col items-center justify-center gap-3 rounded-lg border border-dashed border-stone-200 bg-stone-50/50 px-6 py-12 text-center", className)}>
      <div className="flex h-11 w-11 items-center justify-center rounded-full bg-white text-stone-400 ring-1 ring-stone-200">
        {icon || <Inbox className="h-5 w-5" aria-hidden />}
      </div>
      <div>
        <p className="text-sm font-medium text-stone-900">{title}</p>
        {description && <p className="mt-1 max-w-sm text-sm text-stone-500">{description}</p>}
      </div>
      {action}
    </div>
  );
}

export function ErrorState({
  message,
  onRetry,
  className,
}: {
  message: string;
  onRetry?: () => void;
  className?: string;
}) {
  return (
    <div className={cn("flex flex-col items-center justify-center gap-3 rounded-lg border border-rose-100 bg-rose-50/50 px-6 py-10 text-center", className)}>
      <AlertTriangle className="h-5 w-5 text-rose-500" aria-hidden />
      <p className="text-sm font-medium text-rose-900">{message}</p>
      {onRetry && <Button variant="outline" size="sm" onClick={onRetry}>Try again</Button>}
    </div>
  );
}

export function LoadingRows({ rows = 5 }: { rows?: number }) {
  return (
    <div className="space-y-2 p-1" role="status" aria-label="Loading">
      {Array.from({ length: rows }).map((_, i) => (
        <div key={i} className="h-11 w-full animate-pulse rounded-md bg-stone-100" />
      ))}
    </div>
  );
}

export function LoadingSpinner({ label = "Loading" }: { label?: string }) {
  return (
    <div className="flex min-h-40 items-center justify-center" role="status" aria-label={label}>
      <Loader2 className="h-6 w-6 animate-spin text-emerald-700" aria-hidden />
    </div>
  );
}
