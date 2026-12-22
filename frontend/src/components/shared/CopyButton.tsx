"use client";

// Small copy-to-clipboard icon button with a brief check state and a toast
// confirming what was copied ("Email copied"). Renders nothing for an empty
// value so callers can drop it beside optional fields.

import { useEffect, useRef, useState } from "react";
import { Check, Copy } from "lucide-react";
import { toast } from "sonner";
import { copyText } from "@/shared/utils/clipboard";
import { cn } from "@/shared/utils/cn";

export function CopyButton({
  text,
  label,
  successMessage,
  className,
}: {
  text: string | null | undefined;
  /** What is being copied, e.g. "email" → aria-label "Copy email". */
  label: string;
  /** Toast text on success. Defaults to "<Label> copied". */
  successMessage?: string;
  className?: string;
}) {
  const [copied, setCopied] = useState(false);
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    return () => {
      if (timerRef.current) clearTimeout(timerRef.current);
    };
  }, []);

  const raw = text?.trim();
  if (!raw) return null;

  async function handleCopy() {
    const ok = await copyText(raw!);
    if (!ok) {
      toast.error("Couldn't copy to clipboard — copy it manually instead.");
      return;
    }
    setCopied(true);
    const message = successMessage ?? `${label.charAt(0).toUpperCase()}${label.slice(1)} copied`;
    toast.success(message);
    if (timerRef.current) clearTimeout(timerRef.current);
    timerRef.current = setTimeout(() => setCopied(false), 1500);
  }

  return (
    <button
      type="button"
      data-compact=""
      onClick={() => void handleCopy()}
      aria-label={`Copy ${label}`}
      title={copied ? "Copied" : `Copy ${label}`}
      className={cn(
        "relative rounded p-1 text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring/50 max-sm:after:absolute max-sm:after:-inset-3",
        className,
      )}
    >
      {copied ? (
        <Check className="h-3.5 w-3.5 text-success" aria-hidden="true" />
      ) : (
        <Copy className="h-3.5 w-3.5" aria-hidden="true" />
      )}
    </button>
  );
}
