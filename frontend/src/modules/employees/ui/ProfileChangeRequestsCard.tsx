"use client";

// Employee detail — HR review of ESS profile change requests (issue #108).
// The employee proposes edits; nothing is written until HR approves here.
// Approval is recorded through the approvals chain when the tenant configured
// an EMPLOYEE_PROFILE workflow (an intermediate level keeps the request
// PENDING), otherwise this is the final HR decision.

import { useMemo, useState } from "react";
import { History } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import {
  useDecideProfileChangeRequest,
  useProfileChangeRequests,
} from "@/modules/employees/services/employee-queries";
import { fmtDateTime } from "@/shared/utils/format";
import {
  profileFieldLabel,
  type ProfileChangeRequestDTO,
} from "./employee-profile-types";

const STATUS_VARIANT: Record<string, "default" | "secondary" | "destructive" | "outline"> = {
  PENDING: "secondary",
  APPROVED: "default",
  REJECTED: "destructive",
  CANCELLED: "outline",
};

type PendingDecision = { request: ProfileChangeRequestDTO; action: "approve" | "reject" };

export function ProfileChangeRequestsCard({
  employeeId,
  canWrite,
}: {
  employeeId: string;
  canWrite: boolean;
}) {
  const query = useProfileChangeRequests(employeeId);
  const decide = useDecideProfileChangeRequest(employeeId);
  const [pending, setPending] = useState<PendingDecision | null>(null);
  const [note, setNote] = useState("");

  const rows = useMemo(() => {
    const list = [...(query.data ?? [])];
    list.sort((a, b) => {
      const aPending = a.status === "PENDING" ? 0 : 1;
      const bPending = b.status === "PENDING" ? 0 : 1;
      if (aPending !== bPending) return aPending - bPending;
      return (b.createdAt ?? "").localeCompare(a.createdAt ?? "");
    });
    return list;
  }, [query.data]);

  const pendingCount = rows.filter((r) => r.status === "PENDING").length;

  function close() {
    setPending(null);
    setNote("");
  }

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-2">
        <CardTitle as="h3" className="flex items-center gap-2 text-sm font-medium">
          <History className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          Profile change requests
          {pendingCount > 0 && <Badge variant="secondary">{pendingCount} pending</Badge>}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3 pt-0">
        {query.isLoading ? (
          <Skeleton className="h-20 w-full" />
        ) : query.isError ? (
          <InlineErrorMessage
            message={query.error.message}
            error={query.error}
            onRetry={() => void query.refetch()}
          />
        ) : rows.length === 0 ? (
          <EmptyState
            title="No change requests"
            description="Edits your employees propose from self-service appear here for approval."
            className="py-6"
          />
        ) : (
          rows.map((request) => (
            <div key={request.id} className="rounded-lg border p-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium">
                    {request.employeeName ?? "Employee"}
                    {request.requestedByEmail && (
                      <span className="font-normal text-muted-foreground"> · {request.requestedByEmail}</span>
                    )}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    {request.createdAt ? fmtDateTime(request.createdAt) : "—"}
                  </p>
                </div>
                <Badge variant={STATUS_VARIANT[request.status] ?? "outline"} className="text-xs">
                  {request.status}
                </Badge>
              </div>

              <dl className="mt-2 grid gap-1 text-sm sm:grid-cols-2">
                {Object.entries(request.changes).map(([key, value]) => (
                  <div key={key} className="flex min-w-0 items-baseline gap-1.5">
                    <dt className="shrink-0 text-muted-foreground">{profileFieldLabel(key)}:</dt>
                    <dd className="truncate font-medium">{value ?? "Clear"}</dd>
                  </div>
                ))}
              </dl>

              {request.note && (
                <p className="mt-2 rounded-md bg-muted/50 px-2 py-1.5 text-xs text-muted-foreground">
                  “{request.note}”
                </p>
              )}

              {request.status === "PENDING" && canWrite && (
                <div className="mt-3 flex gap-2">
                  <Button size="sm" onClick={() => setPending({ request, action: "approve" })}>
                    Approve
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    onClick={() => setPending({ request, action: "reject" })}
                  >
                    Reject
                  </Button>
                </div>
              )}

              {request.status !== "PENDING" && request.decidedByEmail && (
                <p className="mt-2 text-xs text-muted-foreground">
                  {request.status === "APPROVED" ? "Approved" : request.status === "REJECTED" ? "Rejected" : "Cancelled"}
                  {" by "}
                  {request.decidedByEmail}
                  {request.decisionNote ? ` · “${request.decisionNote}”` : ""}
                </p>
              )}
            </div>
          ))
        )}

        <FormDialog
          open={Boolean(pending)}
          onOpenChange={(open) => { if (!open) close(); }}
          submitting={decide.isPending}
          title={pending?.action === "approve" ? "Approve profile change?" : "Reject profile change?"}
          description={
            pending?.action === "approve"
              ? "The proposed edits are written to the employee record when this is the final approval level."
              : "The request is rejected and the employee record is left unchanged."
          }
          submitLabel={pending?.action === "approve" ? "Approve" : "Reject"}
          onSubmit={() => {
            if (!pending) return;
            decide.mutate(
              { id: pending.request.id, action: pending.action, note: note.trim() || undefined },
              { onSuccess: close }
            );
          }}
        >
          <Field label="Note (optional)" controlId="profile-change-decision-note">
            <Textarea
              id="profile-change-decision-note"
              className="min-h-16"
              maxLength={1000}
              value={note}
              onChange={(event) => setNote(event.target.value)}
              placeholder="Context for the employee, e.g. why the change was rejected"
            />
          </Field>
        </FormDialog>
      </CardContent>
    </Card>
  );
}
