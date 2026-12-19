"use client";

// Recruitment → offer trail. The offer object is lifecycle-owned (V14
// offer_letter, /api/v1/tenant/lifecycle/offers); recruitment never duplicates
// it. This section links a candidate to its offers by `candidateRef` (the
// candidate id sent on create), lists the draft → sent → accepted/declined/
// withdrawn/expired trail and reuses the lifecycle offer dialogs so both
// surfaces stay one flow. Endpoints are gated `lifecycle:manage`, so the
// section is read-only when the recruiter lacks that permission.
//
// "Download letter" and "Print / save as PDF" render the frozen template
// snapshot client-side: the backend stores the snapshot but has no PDF
// renderer (letter rendering stays in the documents module).

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download, FileSignature, Plus, Printer } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, fmtDateTime } from "@/shared/utils/format";
import type { CandidateDTO } from "@/modules/recruitment/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { OfferCreateDialog, type OfferCreateForm } from "@/modules/lifecycle/ui/OfferCreateDialog";
import { OfferRegenerateDialog, type OfferRegenerateForm } from "@/modules/lifecycle/ui/OfferRegenerateDialog";
import { OfferRespondDialog, type OfferRespondForm } from "@/modules/lifecycle/ui/OfferRespondDialog";
import { OfferSendDialog, type OfferSendForm } from "@/modules/lifecycle/ui/OfferSendDialog";
import { formatOfferPay, OFFERS_URL, type OfferDto } from "@/modules/lifecycle/ui/lifecycle-v14-types";

export const OFFERS_QUERY_KEY = ["lifecycle", "offers"] as const;

/** The tenant offer register (same key as the lifecycle Offers tab). */
export function useOffers(enabled = true) {
  return useQuery({
    queryKey: OFFERS_QUERY_KEY,
    queryFn: () => api.get<{ rows: OfferDto[] }>(OFFERS_URL),
    enabled,
    staleTime: 30_000,
  });
}

/**
 * Effective offer status for display: the backend read already lazily expires
 * SENT offers, but a cached row can pass its expiry while the page is open.
 */
export function effectiveOfferStatus(offer: OfferDto, now: number = Date.now()): string {
  if (
    offer.status === "SENT" &&
    offer.expiresAt &&
    new Date(offer.expiresAt).getTime() < now
  ) {
    return "EXPIRED";
  }
  return offer.status;
}

/** Offers belonging to one candidate, newest first. */
export function offersForCandidate(offers: OfferDto[] | undefined, candidateId: string): OfferDto[] {
  if (!offers) return [];
  return offers
    .filter((o) => o.candidateRef === candidateId)
    .slice()
    .sort((a, b) => (b.createdAt ?? "").localeCompare(a.createdAt ?? ""));
}

/**
 * The most advanced live offer per candidate ref, for the pipeline cards.
 * Accepted wins over sent, sent over draft; closed/withdrawn offers only show
 * when nothing newer is live.
 */
export function latestOfferByCandidate(offers: OfferDto[] | undefined): Map<string, OfferDto> {
  const rank: Record<string, number> = {
    ACCEPTED: 6,
    SENT: 5,
    DRAFT: 4,
    EXPIRED: 3,
    DECLINED: 2,
    WITHDRAWN: 1,
  };
  const byCandidate = new Map<string, OfferDto>();
  for (const offer of offers ?? []) {
    const ref = offer.candidateRef;
    if (!ref) continue;
    const current = byCandidate.get(ref);
    const score = rank[effectiveOfferStatus(offer)] ?? 0;
    const currentScore = current ? rank[effectiveOfferStatus(current)] ?? 0 : -1;
    if (!current || score > currentScore) byCandidate.set(ref, offer);
  }
  return byCandidate;
}

function escapeHtml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

/** Self-contained printable letter from the frozen snapshot + offer fields. */
export function offerLetterHtml(offer: OfferDto): string {
  const name = escapeHtml(offer.candidateName ?? "Candidate");
  const role = escapeHtml(offer.jobTitle ?? "");
  const body = escapeHtml(offer.templateSnapshot ?? offer.compDetail ?? "").replace(/\n/g, "<br />");
  const pay = escapeHtml(formatOfferPay(offer));
  const joining = offer.joiningDate ? escapeHtml(fmtDate(offer.joiningDate)) : "—";
  const expiry = offer.expiresAt ? escapeHtml(fmtDateTime(offer.expiresAt)) : "—";
  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<title>Offer letter — ${name}</title>
<style>
  body { font-family: Georgia, 'Times New Roman', serif; color: #1a1a1a; max-width: 720px; margin: 40px auto; padding: 0 24px; line-height: 1.6; }
  header { border-bottom: 2px solid #1a1a1a; padding-bottom: 12px; margin-bottom: 28px; }
  h1 { font-size: 22px; margin: 0 0 4px; }
  .meta { font-size: 13px; color: #555; }
  .body { white-space: normal; }
  .terms { margin-top: 28px; border-top: 1px solid #ccc; padding-top: 12px; font-size: 14px; }
  .terms dt { font-weight: bold; display: inline; }
  .terms dd { display: inline; margin: 0 0 4px 6px; }
  @media print { body { margin: 0; } }
</style>
</head>
<body>
<header>
  <h1>Offer of employment</h1>
  <p class="meta">${name}${role ? ` · ${role}` : ""} · ${escapeHtml(offer.status ?? "")}</p>
</header>
<div class="body">${body || "<p>Offer letter template body is not available for this offer.</p>"}</div>
<dl class="terms">
  <dt>Compensation:</dt><dd>${pay}</dd><br />
  <dt>Joining date:</dt><dd>${joining}</dd><br />
  <dt>Offer valid until:</dt><dd>${expiry}</dd>
</dl>
</body>
</html>`;
}

/** Download the offer letter as a standalone HTML file (print → PDF). */
export function downloadOfferLetter(offer: OfferDto): void {
  const blob = new Blob([offerLetterHtml(offer)], { type: "text/html;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  const slug = (offer.candidateName ?? "candidate").trim().toLowerCase().replace(/[^a-z0-9]+/g, "-");
  anchor.href = url;
  anchor.download = `offer-letter-${slug || "candidate"}.html`;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}

/** Open the letter in a print window (browser "Save as PDF" produces the PDF). */
export function printOfferLetter(offer: OfferDto): void {
  const win = window.open("", "_blank");
  if (!win) {
    downloadOfferLetter(offer);
    return;
  }
  win.opener = null;
  win.document.write(offerLetterHtml(offer));
  win.document.close();
  win.focus();
  win.print();
}

function toIso(value: string): string | null {
  if (!value) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

/**
 * The offer trail for one candidate. `offers` is the shared register query
 * data; mutations invalidate the shared key so the pipeline badges and the
 * lifecycle Offers tab refresh together.
 */
export function OffersSection({
  candidate,
  jobTitle,
  offers,
  canManage,
}: {
  candidate: CandidateDTO;
  jobTitle?: string;
  offers: OfferDto[] | undefined;
  canManage: boolean;
}) {
  const qc = useQueryClient();
  const [createOpen, setCreateOpen] = useState(false);
  const [sending, setSending] = useState<OfferDto | null>(null);
  const [responding, setResponding] = useState<OfferDto | null>(null);
  const [regenerating, setRegenerating] = useState<OfferDto | null>(null);
  const [withdrawing, setWithdrawing] = useState<OfferDto | null>(null);

  const rows = useMemo(() => offersForCandidate(offers, candidate.id), [offers, candidate.id]);

  const invalidate = () => void qc.invalidateQueries({ queryKey: OFFERS_QUERY_KEY });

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
      toast.success("Offer draft created for this candidate.");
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
    onSuccess: (_data, vars) => {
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

  const initialForm: Partial<OfferCreateForm> = {
    candidateName: candidate.name,
    candidateEmail: candidate.email,
    candidateRef: candidate.id,
    jobTitle: jobTitle ?? candidate.jobTitle,
  };

  return (
    <div className="space-y-3 rounded-lg border p-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="flex items-center gap-1.5 text-sm font-medium">
            <FileSignature className="h-4 w-4" /> Offer trail
          </h3>
          <p className="text-xs text-muted-foreground">
            Drafts, sends, candidate responses and withdraw/regenerate history for this candidate.
          </p>
        </div>
        {canManage && (
          <Button variant="outline" size="sm" onClick={() => setCreateOpen(true)}>
            <Plus className="mr-1.5 h-3.5 w-3.5" /> Create offer
          </Button>
        )}
      </div>

      {!canManage ? (
        <p className="rounded-md border border-dashed px-3 py-2 text-xs text-muted-foreground">
          Offers need the lifecycle-manage permission. Ask an HR admin to grant it to create or send offers from here.
        </p>
      ) : rows.length === 0 ? (
        <p className="rounded-md border border-dashed px-3 py-2 text-xs text-muted-foreground">
          No offer yet. Create a draft from a letter template before moving the candidate to Offer.
        </p>
      ) : (
        <ul className="space-y-2">
          {rows.map((offer) => {
            const status = effectiveOfferStatus(offer);
            return (
              <li key={offer.id} className="rounded-md border bg-muted/20 p-2.5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge value={status} />
                    <span className="text-xs font-medium tabular-nums">{formatOfferPay(offer)}</span>
                    {offer.joiningDate && (
                      <span className="text-xs text-muted-foreground">Joining {fmtDate(offer.joiningDate)}</span>
                    )}
                    {offer.expiresAt && (
                      <span className="text-xs text-muted-foreground">Valid until {fmtDateTime(offer.expiresAt)}</span>
                    )}
                    {offer.supersedesId && (
                      <span className="text-xs text-muted-foreground">Regenerated</span>
                    )}
                  </div>
                  <div className="flex flex-wrap items-center gap-1.5">
                    {offer.status === "DRAFT" && (
                      <Button variant="outline" size="sm" onClick={() => setSending(offer)}>Send</Button>
                    )}
                    {offer.status === "SENT" && (
                      <Button variant="outline" size="sm" onClick={() => setResponding(offer)}>Record response</Button>
                    )}
                    {(offer.status === "DRAFT" || offer.status === "SENT") && (
                      <Button variant="ghost" size="sm" className="text-danger" onClick={() => setWithdrawing(offer)}>
                        Withdraw
                      </Button>
                    )}
                    {offer.status !== "ACCEPTED" && (
                      <Button variant="ghost" size="sm" onClick={() => setRegenerating(offer)}>Regenerate</Button>
                    )}
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label="Download offer letter as HTML"
                      onClick={() => downloadOfferLetter(offer)}
                    >
                      <Download className="mr-1 h-3.5 w-3.5" /> Letter
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label="Print offer letter or save as PDF"
                      onClick={() => printOfferLetter(offer)}
                    >
                      <Printer className="h-3.5 w-3.5" />
                    </Button>
                  </div>
                </div>
                {offer.compSummary && (
                  <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{offer.compSummary}</p>
                )}
                {offer.responseNote && (
                  <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">“{offer.responseNote}”</p>
                )}
              </li>
            );
          })}
        </ul>
      )}

      {canManage && (
        <>
          <OfferCreateDialog
            open={createOpen}
            onOpenChange={setCreateOpen}
            loading={create.isPending}
            initial={initialForm}
            onSubmit={(form) => create.mutate(form)}
          />
          <OfferSendDialog
            offer={sending}
            open={Boolean(sending)}
            onOpenChange={(open) => !open && setSending(null)}
            loading={send.isPending}
            onSubmit={(form) => sending && send.mutate({ id: sending.id, form })}
          />
          <OfferRespondDialog
            offer={responding}
            open={Boolean(responding)}
            onOpenChange={(open) => !open && setResponding(null)}
            loading={respond.isPending}
            onSubmit={(form) => responding && respond.mutate({ id: responding.id, form })}
          />
          <OfferRegenerateDialog
            offer={regenerating}
            open={Boolean(regenerating)}
            onOpenChange={(open) => !open && setRegenerating(null)}
            loading={regenerate.isPending}
            onSubmit={(form) => regenerating && regenerate.mutate({ id: regenerating.id, form })}
          />
          <ConfirmDialog
            open={Boolean(withdrawing)}
            onOpenChange={(open) => !open && setWithdrawing(null)}
            title={`Withdraw the offer for ${withdrawing?.candidateName ?? candidate.name}?`}
            description="The offer is withdrawn and can no longer be accepted. Regenerate to issue a corrected draft."
            confirmLabel="Withdraw offer"
            destructive
            onConfirm={async () => {
              if (withdrawing) await withdraw.mutateAsync(withdrawing.id);
            }}
          />
        </>
      )}
    </div>
  );
}
