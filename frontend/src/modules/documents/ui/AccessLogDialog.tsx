"use client";

// Document access trail — who downloaded this document, when and from where.
//
// Backend: GET /api/v1/tenant/documents/{id}/access-logs
//   → { rows: [{ id, userId, action, ip, createdAt, actorEmail }] }  (latest 50)
// Permission: documents:write or documents:read_all (management), plus the
// caller still needs visibility on the document itself — the endpoint enforces
// both, so this dialog only surfaces the action to managers.
//
// Append-only trail: rows can never be edited or deleted (V2 trigger), which
// is what makes it usable as a compliance record.

import { useQuery } from "@tanstack/react-query";
import { History } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime } from "@/shared/utils/format";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Skeleton } from "@/components/ui/skeleton";
import { Badge } from "@/components/ui/badge";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import type { DocumentAccessLogDTO } from "@/modules/documents/types";

/** Legacy rows (pre-V41) carry no email — show a short member id instead. */
function actorLabel(row: DocumentAccessLogDTO): string {
  if (row.actorEmail) return row.actorEmail;
  return row.userId ? `Member ${row.userId.slice(0, 8)}` : "Unknown actor";
}

export function AccessLogDialog({
  document,
  open,
  onOpenChange,
}: {
  document: { id: string; name: string } | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const documentId = document?.id;
  const logsQ = useQuery({
    queryKey: ["documents", "access-logs", documentId],
    queryFn: () =>
      api.get<{ rows: DocumentAccessLogDTO[] }>(
        `/api/v1/tenant/documents/${documentId}/access-logs`
      ),
    enabled: open && !!documentId,
  });

  const rows = logsQ.data?.rows ?? [];

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <History className="h-4 w-4" aria-hidden />
            Access trail
          </DialogTitle>
          <DialogDescription>
            {document?.name ?? "Document"} — the latest 50 downloads recorded for this document.
            The trail is append-only and cannot be edited.
          </DialogDescription>
        </DialogHeader>

        {logsQ.isLoading ? (
          <Skeleton className="h-28 w-full" />
        ) : logsQ.isError ? (
          <InlineErrorMessage
            message={logsQ.error instanceof Error ? logsQ.error.message : "Could not load the access trail."}
            error={logsQ.error} onRetry={() => void logsQ.refetch()}
          />
        ) : rows.length === 0 ? (
          <p className="rounded-lg border p-3 text-sm text-muted-foreground">
            No downloads recorded yet. Rows appear here every time someone downloads this document.
          </p>
        ) : (
          <div className="divide-y rounded-lg border">
            <div className="hidden grid-cols-[1fr_auto] gap-3 px-3 py-2 text-xs font-semibold uppercase tracking-wide text-muted-foreground sm:grid">
              <span>Who / when</span>
              <span>Action</span>
            </div>
            {rows.map((row) => (
              <div
                key={row.id}
                className="grid gap-1.5 px-3 py-2.5 text-sm sm:grid-cols-[1fr_auto] sm:items-center sm:gap-3"
              >
                <div className="min-w-0">
                  <p className="truncate font-medium">{actorLabel(row)}</p>
                  <p className="text-xs text-muted-foreground">
                    {fmtDateTime(row.createdAt)}
                    {row.ip ? ` · IP ${row.ip}` : ""}
                    {row.documentVersionId ? " · earlier version" : ""}
                  </p>
                </div>
                <Badge variant="outline" className="w-fit text-xs">
                  {row.action === "DOWNLOAD" ? "Downloaded" : row.action.toLowerCase()}
                </Badge>
              </div>
            ))}
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
