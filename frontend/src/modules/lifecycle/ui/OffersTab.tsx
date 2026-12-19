"use client";

// WorkZen HR — Onboarding & Exit: Offers tab (V14). Offer register with
// DRAFT → SENT → ACCEPTED/DECLINED flow, lazy EXPIRED, withdraw and
// regenerate (new draft linked via supersedesId). All endpoints are gated
// lifecycle:manage server-side; candidate responses are HR-recorded here.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { FileSignature, Plus, RefreshCw } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, fmtDateTime } from "@/shared/utils/format";
import { ExportButton, type ExportColumn } from "@/components/export/export-button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { OfferCreateDialog, type OfferCreateForm } from "./OfferCreateDialog";
import { OfferRegenerateDialog, type OfferRegenerateForm } from "./OfferRegenerateDialog";
import { OfferRespondDialog, type OfferRespondForm } from "./OfferRespondDialog";
import { OfferSendDialog, type OfferSendForm } from "./OfferSendDialog";
import { SignatureDialog } from "@/modules/documents/ui/SignatureDialog";
import { formatOfferPay, OFFERS_URL, type OfferDto } from "./lifecycle-v14-types";

const OFFER_EXPORT_COLUMNS: ExportColumn<OfferDto>[] = [
  { key: "candidateName", label: "Candidate", format: (v) => (v == null ? "" : String(v)) },
  { key: "candidateEmail", label: "Email", format: (v) => (v == null ? "" : String(v)) },
  { key: "jobTitle", label: "Job title", format: (v) => (v == null ? "" : String(v)) },
  { key: "status", label: "Status" },
  { key: "payScheduleAmount", label: "Pay", format: (_v, r) => formatOfferPay(r) },
  { key: "joiningDate", label: "Joining", format: (v) => (v == null ? "" : String(v)) },
  { key: "expiresAt", label: "Expires", format: (v) => (v == null ? "" : String(v)) },
];

const EMPTY_OFFER_ROWS: OfferDto[] = [];
const offerRowKey = (o: OfferDto) => o.id;

/** datetime-local value → ISO instant string (or null when blank). */
function toIso(value: string): string | null {
  if (!value) return null;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

export function OffersTab() {
  const qc = useQueryClient();
  const [createOpen, setCreateOpen] = useState(false);
  const [sending, setSending] = useState<OfferDto | null>(null);
  const [responding, setResponding] = useState<OfferDto | null>(null);
  const [regenerating, setRegenerating] = useState<OfferDto | null>(null);
  const [withdrawing, setWithdrawing] = useState<OfferDto | null>(null);
  const [signing, setSigning] = useState<OfferDto | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["lifecycle", "offers"],
    queryFn: () => api.get<{ rows: OfferDto[] }>(OFFERS_URL),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const invalidate = useCallback(() => {
    void qc.invalidateQueries({ queryKey: ["lifecycle", "offers"] });
  }, [qc]);

  const create = useMutation({
    mutationFn: (form: OfferCreateForm) =>
      api.post(OFFERS_URL, {
        candidateName: form.candidateName.trim(),
        candidateEmail: form.candidateEmail.trim() || null,
        candidateRef: form.candidateRef.trim() || null,
        jobTitle: form.jobTitle.trim() || null,
        templateId: form.templateId || null,
        compSummary: form.compSummary.trim() || null,
        compDetail: form.compDetail.trim() || null,
        payScheduleType: form.payScheduleType,
        payScheduleAmount: form.payScheduleAmount ? Number(form.payScheduleAmount) : null,
        currency: form.currency.trim() || "INR",
        joiningDate: form.joiningDate || null,
        expiresAt: toIso(form.expiresAt),
      }),
    onSuccess: () => {
      toast.success("Offer draft created — send it when ready.");
      setCreateOpen(false);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const send = useMutation({
    mutationFn: ({ id, form }: { id: string; form: OfferSendForm }) =>
      api.post(`${OFFERS_URL}/${id}/send`, { validityDays: Number(form.validityDays) }),
    onSuccess: () => {
      toast.success("Offer sent.");
      setSending(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const respond = useMutation({
    mutationFn: ({ id, form }: { id: string; form: OfferRespondForm }) =>
      api.post(`${OFFERS_URL}/${id}/response`, {
        action: form.action,
        note: form.note.trim() || null,
      }),
    onSuccess: (_d, vars) => {
      toast.success(vars.form.action === "ACCEPT" ? "Offer marked accepted." : "Offer marked declined.");
      setResponding(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const withdraw = useMutation({
    mutationFn: (id: string) => api.post(`${OFFERS_URL}/${id}/withdraw`, {}),
    onSuccess: () => {
      toast.success("Offer withdrawn.");
      setWithdrawing(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const regenerate = useMutation({
    mutationFn: ({ id, form }: { id: string; form: OfferRegenerateForm }) =>
      api.post(`${OFFERS_URL}/${id}/regenerate`, {
        candidateEmail: form.candidateEmail.trim() || null,
        compSummary: form.compSummary.trim() || null,
        compDetail: form.compDetail.trim() || null,
        payScheduleType: form.payScheduleType || null,
        payScheduleAmount: form.payScheduleAmount ? Number(form.payScheduleAmount) : null,
        joiningDate: form.joiningDate || null,
        expiresAt: toIso(form.expiresAt),
      }),
    onSuccess: () => {
      toast.success("New draft regenerated from this offer.");
      setRegenerating(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? EMPTY_OFFER_ROWS;

  const columns = useMemo<Column<OfferDto>[]>(
    () => [
      {
        key: "candidate",
        header: "Candidate",
        render: (o) => (
          <div className="flex items-center gap-2.5">
            <UserAvatar name={o.candidateName ?? o.candidateEmail ?? "?"} className="h-7 w-7" />
            <div className="min-w-0">
              <p className="truncate font-medium">{o.candidateName ?? "—"}</p>
              <p className="truncate text-xs text-muted-foreground">
                {o.candidateEmail ?? o.candidateRef ?? ""}
                {o.jobTitle ? ` · ${o.jobTitle}` : ""}
              </p>
              {o.compSummary && <p className="mt-0.5 line-clamp-1 text-xs text-muted-foreground">{o.compSummary}</p>}
            </div>
          </div>
        ),
      },
      {
        key: "status",
        header: "Status",
        render: (o) => (
          <div className="space-y-1">
            <StatusBadge value={o.status} />
            {o.esignStatus && o.esignStatus !== "NOT_REQUESTED" && (
              <p className="text-xs text-muted-foreground">
                e-sign: {o.esignStatus.replace(/_/g, " ")}
                {o.esignEnvelopeId ? ` · ${o.esignEnvelopeId}` : ""}
              </p>
            )}
            {o.supersedesId && (
              <p className="text-xs text-muted-foreground">Regenerated offer</p>
            )}
            {o.responseNote && o.status !== "WITHDRAWN" && (
              <p className="line-clamp-1 max-w-44 text-xs text-muted-foreground" title={o.responseNote}>
                “{o.responseNote}”
              </p>
            )}
          </div>
        ),
      },
      {
        key: "pay",
        header: "Pay schedule",
        render: (o) => <span className="whitespace-nowrap font-medium tabular-nums">{formatOfferPay(o)}</span>,
      },
      {
        key: "joining",
        header: "Joining",
        render: (o) => <span className="text-muted-foreground">{fmtDate(o.joiningDate)}</span>,
      },
      {
        key: "expires",
        header: "Expires",
        render: (o) =>
          o.expiresAt ? (
            <span className="whitespace-nowrap text-muted-foreground">{fmtDateTime(o.expiresAt)}</span>
          ) : (
            <span className="text-muted-foreground">—</span>
          ),
      },
      {
        key: "actions",
        header: "",
        className: "min-w-44",
        render: (o) => (
          <div className="flex flex-wrap items-center justify-end gap-1.5">
            {o.status === "DRAFT" && (
              <Button variant="outline" size="sm" onClick={() => setSending(o)}>
                Send
              </Button>
            )}
            {o.status === "SENT" && (
              <Button variant="outline" size="sm" onClick={() => setResponding(o)}>
                Record response
              </Button>
            )}
            {(o.status === "DRAFT" || o.status === "SENT") && (
              <Button variant="ghost" size="sm" className="text-danger hover:text-danger dark:text-danger" onClick={() => setWithdrawing(o)}>
                Withdraw
              </Button>
            )}
            {o.status !== "ACCEPTED" && (
              <Button variant="ghost" size="sm" onClick={() => setSigning(o)}>
                <FileSignature className="mr-1 h-3.5 w-3.5" /> E-sign
              </Button>
            )}
            {o.status !== "ACCEPTED" && (
              <Button variant="ghost" size="sm" onClick={() => setRegenerating(o)}>
                <RefreshCw className="mr-1 h-3.5 w-3.5" /> Regenerate
              </Button>
            )}
          </div>
        ),
      },
    ],
    [setSending, setResponding, setWithdrawing, setRegenerating]
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="max-w-2xl text-sm text-muted-foreground">
          Offers are drafted from letter templates, sent with an expiry, and answered by the candidate (recorded here
          by HR). Sending past the expiry reads <span className="font-medium">Expired</span>; regenerate to re-issue
          with overrides.
        </p>
        <Button size="sm" onClick={() => setCreateOpen(true)}>
          <Plus className="mr-1.5 h-4 w-4" /> Create offer
        </Button>
      </div>

      {isError ? (
        <InlineErrorMessage message={error.message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={isLoading}
          rowKey={offerRowKey}
          compact
          exportSlot={
            <ExportButton rows={rows} columns={OFFER_EXPORT_COLUMNS} filename="offers.csv" formats={["csv", "excel"]} />
          }
          emptyState={
            <EmptyState
              icon={FileSignature}
              title="No offers yet"
              description="Create a draft offer from a letter template, send it to the candidate and record their response here."
              action={
                <Button onClick={() => setCreateOpen(true)}>
                  <Plus className="mr-1.5 h-4 w-4" /> Create offer
                </Button>
              }
            />
          }
        />
      )}

      <OfferCreateDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        loading={create.isPending}
        onSubmit={(form) => create.mutate(form)}
      />

      <OfferSendDialog
        offer={sending}
        open={Boolean(sending)}
        onOpenChange={(o) => !o && setSending(null)}
        loading={send.isPending}
        onSubmit={(form) => sending && send.mutate({ id: sending.id, form })}
      />

      <OfferRespondDialog
        offer={responding}
        open={Boolean(responding)}
        onOpenChange={(o) => !o && setResponding(null)}
        loading={respond.isPending}
        onSubmit={(form) => responding && respond.mutate({ id: responding.id, form })}
      />

      <OfferRegenerateDialog
        offer={regenerating}
        open={Boolean(regenerating)}
        onOpenChange={(o) => !o && setRegenerating(null)}
        loading={regenerate.isPending}
        onSubmit={(form) => regenerating && regenerate.mutate({ id: regenerating.id, form })}
      />

      <SignatureDialog
        open={Boolean(signing)}
        onOpenChange={(o) => !o && setSigning(null)}
        subjectType="OFFER"
        subjectId={signing?.id ?? ""}
        subjectTitle={signing ? `Offer · ${signing.candidateName ?? signing.candidateEmail ?? signing.id}` : "Offer"}
        canManage
      />

      <ConfirmDialog
        open={Boolean(withdrawing)}
        onOpenChange={(o) => !o && setWithdrawing(null)}
        title={`Withdraw the offer for ${withdrawing?.candidateName ?? "this candidate"}?`}
        description="The offer is withdrawn and can no longer be accepted. Regenerate to issue a corrected draft."
        confirmLabel="Withdraw offer"
        destructive
        onConfirm={async () => {
          if (withdrawing) await withdraw.mutateAsync(withdrawing.id);
        }}
      />
    </div>
  );
}
