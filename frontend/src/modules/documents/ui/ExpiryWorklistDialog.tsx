"use client";

// Expiry worklist (issue #116):
//   GET  /api/v1/tenant/documents/expiring?days=60
//   POST /api/v1/tenant/documents/expiry-reminders  (documents:write)
// Buckets are non-overlapping (expired / 7 / 30 / 60 days) and the reminder
// action sends an in-app notification to each document's linked employee.
// A scheduled nightly reminder job is future work (documented in the module).

import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
import { AlertTriangle, BellRing, CalendarClock } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate } from "@/shared/utils/format";
import type {
  DocumentExpiryReminderResult,
  DocumentExpirySummaryDTO,
} from "@/modules/documents/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Badge } from "@/components/ui/badge";
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";
import { expiryBucketLabel, expiryBucket } from "./document-lifecycle";

export function ExpiryWorklistDialog({
  open,
  onOpenChange,
  canWrite,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  canWrite: boolean;
}) {
  const [days] = useState(60);
  const summaryQ = useQuery({
    queryKey: ["documents", "expiring", days],
    queryFn: () => api.get<DocumentExpirySummaryDTO>(`/api/v1/tenant/documents/expiring?days=${days}`),
    enabled: open,
  });

  const remind = useMutation({
    mutationFn: () =>
      api.post<DocumentExpiryReminderResult>("/api/v1/tenant/documents/expiry-reminders", { days: 30 }),
    onSuccess: (result) => {
      toast.success(
        `Reminders: ${result.notified} sent${result.skipped ? `, ${result.skipped} skipped (no linked employee)` : ""}.`
      );
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const summary = summaryQ.data;
  const rows = summary?.rows ?? [];

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <CalendarClock className="h-4 w-4" aria-hidden />
            Expiry worklist
          </DialogTitle>
          <DialogDescription>
            Documents expiring in the next {days} days (and already expired ones), bucketed so
            the urgent renewals are on top. Reminders are in-app notifications to the linked employee.
          </DialogDescription>
        </DialogHeader>

        {summaryQ.isLoading ? (
          <Skeleton className="h-40 w-full" />
        ) : summaryQ.isError ? (
          <InlineErrorMessage
            message={summaryQ.error instanceof Error ? summaryQ.error.message : "Could not load the expiry worklist."}
            error={summaryQ.error}
            onRetry={() => void summaryQ.refetch()}
          />
        ) : (
          <>
            <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
              <Stat label="Expired" value={summary?.expired ?? 0} tone="danger" />
              <Stat label="≤ 7 days" value={summary?.dueIn7Days ?? 0} tone="warning" />
              <Stat label="≤ 30 days" value={summary?.dueIn30Days ?? 0} tone="warning" />
              <Stat label="≤ 60 days" value={summary?.dueIn60Days ?? 0} tone="neutral" />
            </div>

            {rows.length === 0 ? (
              <p className="rounded-lg border p-3 text-sm text-muted-foreground">
                Nothing is expiring in this window. Documents with an expiry date appear here
                automatically.
              </p>
            ) : (
              <ul className="divide-y rounded-lg border">
                {rows.map((row) => (
                  <li key={row.document.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium">{row.document.name}</p>
                      <p className="truncate text-xs text-muted-foreground">
                        {row.document.employeeName ?? "Not linked to an employee"}
                        {row.document.expiresAt ? ` · expires ${fmtDate(row.document.expiresAt)}` : ""}
                      </p>
                    </div>
                    <Badge variant="outline" className="text-xs">
                      {expiryBucketLabel(row.bucket ?? expiryBucket(row.daysUntilExpiry))}
                    </Badge>
                  </li>
                ))}
              </ul>
            )}

            {canWrite && (
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border bg-muted/30 p-3">
                <p className="text-xs text-muted-foreground">
                  Sends one in-app reminder per document expiring within 30 days to its linked employee.
                </p>
                <MutButton loading={remind.isPending} disabled={rows.length === 0} onClick={() => remind.mutate()}>
                  <BellRing className="mr-1.5 h-4 w-4" /> Send reminders
                </MutButton>
              </div>
            )}
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

function Stat({ label, value, tone }: { label: string; value: number; tone: "danger" | "warning" | "neutral" }) {
  const toneClass =
    tone === "danger"
      ? "border-danger/25 bg-danger-subtle text-danger"
      : tone === "warning"
        ? "border-warning/30 bg-warning-subtle text-warning"
        : "border-border bg-neutral-subtle text-muted-foreground";
  return (
    <div className={`rounded-lg border p-3 ${toneClass}`}>
      <p className="flex items-center gap-1 text-xs">
        {tone !== "neutral" && <AlertTriangle className="h-3 w-3" aria-hidden />}
        {label}
      </p>
      <p className="text-xl font-semibold tabular-nums">{value}</p>
    </div>
  );
}
