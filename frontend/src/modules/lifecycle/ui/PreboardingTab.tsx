"use client";

// WorkZen HR — Onboarding & Exit: Preboarding tab (V14). Register of
// invited/submitted/verified/converted candidates. Invite and re-invite
// mint a raw token returned exactly once — the show-once InviteTokenDialog
// (owned here) presents it for copy + out-of-band delivery. Detail handles
// submission, field reviews, verify and convert (see
// PreboardingDetailDialog).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Eye, KeyRound, Plus, UserPlus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate } from "@/shared/utils/format";
import { ExportButton, type ExportColumn } from "@/components/export/export-button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { InviteTokenDialog, type IssuedInvite } from "./InviteTokenDialog";
import { PreboardingDetailDialog } from "./PreboardingDetailDialog";
import { PreboardingInviteDialog, type PreboardingInviteForm } from "./PreboardingInviteDialog";
import { PREBOARDING_URL, type PreboardingDto } from "./lifecycle-v14-types";
import { cn } from "@/shared/utils/cn";

const PREBOARDING_EXPORT_COLUMNS: ExportColumn<PreboardingDto>[] = [
  { key: "firstName", label: "First name", format: (v) => (v == null ? "" : String(v)) },
  { key: "lastName", label: "Last name", format: (v) => (v == null ? "" : String(v)) },
  { key: "email", label: "Email", format: (v) => (v == null ? "" : String(v)) },
  { key: "status", label: "Status" },
  { key: "joiningDate", label: "Joining", format: (v) => (v == null ? "" : String(v)) },
  { key: "inviteExpiresAt", label: "Invite expires", format: (v) => (v == null ? "" : String(v)) },
  { key: "submittedAt", label: "Submitted", format: (v) => (v == null ? "" : String(v)) },
];

const EMPTY_ROWS: PreboardingDto[] = [];
const rowKey = (r: PreboardingDto) => r.id;

export function PreboardingTab() {
  const qc = useQueryClient();
  const [inviteOpen, setInviteOpen] = useState(false);
  const [viewing, setViewing] = useState<PreboardingDto | null>(null);
  const [reinviting, setReinviting] = useState<PreboardingDto | null>(null);
  const [issued, setIssued] = useState<IssuedInvite | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["lifecycle", "preboarding"],
    queryFn: () => api.get<{ rows: PreboardingDto[] }>(PREBOARDING_URL),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const invalidate = useCallback(() => {
    void qc.invalidateQueries({ queryKey: ["lifecycle", "preboarding"] });
  }, [qc]);

  const invite = useMutation({
    mutationFn: async (form: PreboardingInviteForm): Promise<IssuedInvite> => {
      const res = await api.post<{ record: PreboardingDto; inviteToken: string }>(`${PREBOARDING_URL}/invite`, {
        firstName: form.firstName.trim(),
        lastName: form.lastName.trim() || null,
        email: form.email.trim() || null,
        phone: form.phone.trim() || null,
        candidateRef: form.candidateRef.trim() || null,
        hrPartner: form.hrPartner.trim() || null,
        expiresInDays: Number(form.expiresInDays),
      });
      return { record: res.record, inviteToken: res.inviteToken };
    },
    onSuccess: (result) => {
      setInviteOpen(false);
      invalidate();
      // Raw token is shown exactly once via the token dialog.
      setIssued(result);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const reinvite = useMutation({
    mutationFn: async (id: string): Promise<IssuedInvite> => {
      const res = await api.post<{ record: PreboardingDto; inviteToken: string }>(
        `${PREBOARDING_URL}/${id}/reinvite`,
        {}
      );
      return { record: res.record, inviteToken: res.inviteToken };
    },
    onSuccess: (result) => {
      setReinviting(null);
      invalidate();
      setIssued(result);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? EMPTY_ROWS;

  const columns = useMemo<Column<PreboardingDto>[]>(
    () => [
      {
        key: "candidate",
        header: "Candidate",
        render: (r) => {
          const name = `${r.firstName ?? ""} ${r.lastName ?? ""}`.trim();
          return (
            <div className="flex items-center gap-2.5">
              <UserAvatar name={name || r.email || "?"} className="h-7 w-7" />
              <div className="min-w-0">
                <p className="truncate font-medium">{name || "—"}</p>
                <p className="truncate text-xs text-muted-foreground">
                  {r.email ?? r.candidateRef ?? ""}
                  {r.phone ? ` · ${r.phone}` : ""}
                </p>
              </div>
            </div>
          );
        },
      },
      {
        key: "status",
        header: "Status",
        render: (r) => (
          <div className="flex flex-wrap items-center gap-1.5">
            <StatusBadge value={r.status} />
            {r.openReviewCount > 0 && (
              <Badge
                variant="outline"
                className={cn(
                  "font-medium",
                  "border-warning/30 bg-warning-subtle text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning"
                )}
              >
                {r.openReviewCount} open review{r.openReviewCount === 1 ? "" : "s"}
              </Badge>
            )}
          </div>
        ),
      },
      {
        key: "joining",
        header: "Joining",
        render: (r) => <span className="text-muted-foreground">{fmtDate(r.joiningDate)}</span>,
      },
      {
        key: "inviteExpires",
        header: "Invite expires",
        render: (r) => <span className="text-muted-foreground">{fmtDate(r.inviteExpiresAt)}</span>,
      },
      {
        key: "submitted",
        header: "Submitted",
        render: (r) =>
          r.submittedAt ? (
            <span className="text-muted-foreground">{fmtDate(r.submittedAt)}</span>
          ) : (
            <span className="text-muted-foreground">—</span>
          ),
      },
      {
        key: "actions",
        header: "",
        className: "min-w-40",
        render: (r) => (
          <div className="flex items-center justify-end gap-1.5">
            <Button variant="outline" size="sm" onClick={() => setViewing(r)}>
              <Eye className="mr-1 h-3.5 w-3.5" /> View
            </Button>
            {r.status !== "VERIFIED" && r.status !== "CONVERTED" && (
              <Button variant="ghost" size="sm" onClick={() => setReinviting(r)}>
                <KeyRound className="mr-1 h-3.5 w-3.5" /> Re-invite
              </Button>
            )}
          </div>
        ),
      },
    ],
    [setViewing, setReinviting]
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="max-w-2xl text-sm text-muted-foreground">
          Candidates complete their details through a one-time invite link, HR reviews flagged fields, verifies, then
          converts them into employee records with a seeded onboarding checklist.
        </p>
        <Button size="sm" onClick={() => setInviteOpen(true)}>
          <Plus className="mr-1.5 h-4 w-4" /> Invite candidate
        </Button>
      </div>

      {isError ? (
        <InlineErrorMessage message={error.message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={isLoading}
          rowKey={rowKey}
          compact
          exportSlot={
            <ExportButton rows={rows} columns={PREBOARDING_EXPORT_COLUMNS} filename="preboarding.csv" formats={["csv", "excel"]} />
          }
          emptyState={
            <EmptyState
              icon={UserPlus}
              title="No preboarding candidates yet"
              description="Invite a candidate to mint their one-time link, then record and review their submission here."
              action={
                <Button onClick={() => setInviteOpen(true)}>
                  <Plus className="mr-1.5 h-4 w-4" /> Invite candidate
                </Button>
              }
            />
          }
        />
      )}

      <PreboardingInviteDialog
        open={inviteOpen}
        onOpenChange={setInviteOpen}
        loading={invite.isPending}
        onSubmit={(form) => invite.mutate(form)}
      />

      <PreboardingDetailDialog
        record={viewing}
        open={Boolean(viewing)}
        onOpenChange={(o) => !o && setViewing(null)}
        onIssuedInvite={(result) => {
          setIssued(result);
        }}
      />

      <InviteTokenDialog issued={issued} onOpenChange={(o) => !o && setIssued(null)} />

      <ConfirmDialog
        open={Boolean(reinviting)}
        onOpenChange={(o) => !o && setReinviting(null)}
        title={`Re-invite ${reinviting ? `${reinviting.firstName ?? ""} ${reinviting.lastName ?? ""}`.trim() : "this candidate"}?`}
        description="Mints a fresh invite token (the old one stops working) and resets the 7-day expiry. The new token is shown once, right after."
        confirmLabel="Re-invite"
        onConfirm={async () => {
          if (reinviting) await reinvite.mutateAsync(reinviting.id);
        }}
      />
    </div>
  );
}
