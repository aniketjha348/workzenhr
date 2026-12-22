"use client";

// Masked-by-default sensitive value with an explicit reveal toggle
// (Frappe HR's masked-reveal pattern). Hidden state renders only mask
// characters — the real value is not in the DOM until the visitor asks.

import { useState } from "react";
import { Eye, EyeOff } from "lucide-react";
import { cn } from "@/shared/utils/cn";

/** Masks all but the last two characters, e.g. "+91 98765 43210" → "••••••••10". */
export function maskSecret(value: string): string {
  const trimmed = value.trim();
  if (trimmed.length <= 2) return "••";
  return `${"•".repeat(Math.min(8, Math.max(3, trimmed.length - 2)))}${trimmed.slice(-2)}`;
}

export function RevealValue({
  value,
  label,
  format,
  emptyText = "—",
  className,
}: {
  value: string | null | undefined;
  /** Accessible name of the value, e.g. "phone number" → "Reveal phone number". */
  label: string;
  /** Renders the revealed value (e.g. a formatted date); defaults to plain text. */
  format?: (value: string) => React.ReactNode;
  emptyText?: string;
  className?: string;
}) {
  const [revealed, setRevealed] = useState(false);
  const raw = value?.trim();
  if (!raw) return <span className="text-muted-foreground">{emptyText}</span>;
  const shown = revealed ? (format ? format(raw) : raw) : maskSecret(raw);
  const toggleLabel = revealed ? `Hide ${label}` : `Reveal ${label}`;
  return (
    <span className={cn("inline-flex items-center justify-end gap-1.5", className)}>
      <span className="tabular-nums">{shown}</span>
      <button
        type="button"
        onClick={() => setRevealed((r) => !r)}
        aria-label={toggleLabel}
        aria-pressed={revealed}
        title={toggleLabel}
        className="relative rounded p-1 text-muted-foreground hover:bg-muted hover:text-foreground focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring max-sm:after:absolute max-sm:after:-inset-3"
      >
        {revealed ? (
          <EyeOff className="h-3.5 w-3.5" aria-hidden="true" />
        ) : (
          <Eye className="h-3.5 w-3.5" aria-hidden="true" />
        )}
      </button>
    </span>
  );
}
