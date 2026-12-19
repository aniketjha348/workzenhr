"use client";

// Expenses -- inline receipt viewer (issue #115).
//
// The receipt endpoint is authenticated and returns the bytes inline, so the
// browser fetches it with the session cookie and renders a local object URL:
// approvers and finance view the file without downloading it. Only the
// backend-accepted formats (PDF/PNG/JPEG/WebP) get a viewer; anything else
// keeps the plain "open" affordance.
import { useEffect, useState } from "react";
import { ExternalLink, FileText, Paperclip } from "lucide-react";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { fetchReceiptObjectUrl, formatBytes, receiptKind } from "@/modules/expenses/services/receipt";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";

interface ReceiptBlob {
  url: string;
  kind: "image" | "pdf" | "other";
}

export function ReceiptPreview({ claim, className }: { claim: ExpenseClaimDTO; className?: string }) {
  if (!claim.hasReceipt) return null;
  // Keyed body: a different claim/receipt remounts instead of resetting state
  // from an effect.
  return <ReceiptBody key={`${claim.id}:${claim.receiptMime ?? ""}`} claim={claim} className={className} />;
}

function ReceiptBody({ claim, className }: { claim: ExpenseClaimDTO; className?: string }) {
  const [blob, setBlob] = useState<ReceiptBlob | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    let objectUrl: string | null = null;
    fetchReceiptObjectUrl(claim.id)
      .then((result) => {
        if (cancelled) {
          URL.revokeObjectURL(result.url);
          return;
        }
        objectUrl = result.url;
        setBlob(result);
      })
      .catch((err: unknown) => {
        if (!cancelled) setError(err instanceof Error ? err.message : "Could not load the receipt.");
      });
    return () => {
      cancelled = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [claim.id]);

  return (
    <div className={`space-y-2 rounded-lg border bg-muted/20 p-3 ${className ?? ""}`}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex min-w-0 items-center gap-2 text-sm">
          <Paperclip className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
          <span className="truncate font-medium">{claim.receiptName ?? "Receipt"}</span>
          {claim.receiptSize != null && (
            <span className="shrink-0 text-xs text-muted-foreground">{formatBytes(claim.receiptSize)}</span>
          )}
        </div>
        {blob && (
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => window.open(blob.url, "_blank", "noopener,noreferrer")}
          >
            <ExternalLink className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Open
          </Button>
        )}
      </div>

      {error ? (
        <p role="alert" className="text-sm text-danger">
          {error}
        </p>
      ) : !blob ? (
        <Skeleton className="h-32 w-full" />
      ) : blob.kind === "image" ? (
        <img
          src={blob.url}
          alt={`Receipt ${claim.receiptName ?? ""}`.trim()}
          className="max-h-72 w-auto max-w-full rounded-md border bg-background object-contain"
        />
      ) : blob.kind === "pdf" ? (
        <iframe
          src={blob.url}
          title={`Receipt ${claim.receiptName ?? ""}`.trim()}
          className="h-64 w-full rounded-md border bg-background"
        />
      ) : (
        <div className="flex items-center gap-2 text-sm text-muted-foreground">
          <FileText className="h-4 w-4" aria-hidden="true" /> This format has no inline viewer.
        </div>
      )}
    </div>
  );
}

/** Preview of the file picked in the wizard, before the claim is created. */
export function LocalReceiptPreview({ file }: { file: File | null }) {
  if (!file) return null;
  return <LocalReceiptBody key={`${file.name}:${file.size}:${file.lastModified}`} file={file} />;
}

function LocalReceiptBody({ file }: { file: File }) {
  // Lazy initializer mints the object URL once per mounted file; the effect
  // only performs the cleanup (no setState in the effect body).
  const [url] = useState(() => URL.createObjectURL(file));
  useEffect(() => () => URL.revokeObjectURL(url), [url]);
  const kind = receiptKind(file.type, file.name);

  return (
    <div className="space-y-2 rounded-lg border bg-muted/20 p-3">
      <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
        <span className="flex min-w-0 items-center gap-2">
          <Paperclip className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
          <span className="truncate font-medium">{file.name}</span>
        </span>
        <span className="text-xs text-muted-foreground">{formatBytes(file.size)}</span>
      </div>
      {kind === "image" ? (
        <img src={url} alt={`Preview of ${file.name}`} className="max-h-56 w-auto max-w-full rounded-md border bg-background object-contain" />
      ) : kind === "pdf" ? (
        <iframe src={url} title={`Preview of ${file.name}`} className="h-56 w-full rounded-md border bg-background" />
      ) : (
        <p className="text-sm text-muted-foreground">This format has no inline preview.</p>
      )}
    </div>
  );
}
