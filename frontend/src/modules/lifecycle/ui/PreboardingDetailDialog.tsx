"use client";

// WorkZen HR — Onboarding & Exit: preboarding detail dialog (V14). Status
// timeline, submitted-data view (bank/PAN shown as masked last-4 exactly as
// the API returns them), field-review panel, and the lifecycle actions:
// record/edit submission, flag field, resolve review, verify (blocked
// while reviews are OPEN), convert to employee, re-invite (show-once token
// handed back to the tab via onIssuedInvite).

import { useCallback, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, Flag, KeyRound, Pencil, ShieldCheck, UserCheck } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, fmtDateTime, inr } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";
import { FlagFieldDialog, ResolveReviewDialog, type ResolveReviewForm } from "./PreboardingReviewDialogs";
import { PreboardingSubmitDialog, type PreboardingSubmitForm } from "./PreboardingSubmitDialog";
import type { IssuedInvite } from "./InviteTokenDialog";
import {
  flagableFieldLabel,
  maskLast4,
  PREBOARDING_URL,
  type FieldReviewDto,
  type PreboardingDto,
} from "./lifecycle-v14-types";

interface DetailResponse {
  record: PreboardingDto;
  reviews: FieldReviewDto[];
}

function DetailField({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className="mt-0.5 truncate text-sm font-medium" title={value}>
        {value}
      </dd>
    </div>
  );
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div>
      <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">{title}</p>
      <dl className="mt-2 grid grid-cols-2 gap-x-4 gap-y-3 sm:grid-cols-3">{children}</dl>
    </div>
  );
}

const TIMELINE_STEPS = ["Invited", "Submitted", "Verified", "Converted"] as const;

function StatusTimeline({ record }: { record: PreboardingDto }) {
  const dates = [record.createdAt, record.submittedAt, record.verifiedAt, record.convertedAt];
  const reached = TIMELINE_STEPS.map((_, i) => Boolean(dates[i]));
  let currentIndex = -1;
  reached.forEach((r, i) => {
    if (r) currentIndex = i;
  });
  return (
    <div>
      <div className="flex flex-wrap items-center gap-2">
        <ol className="flex flex-wrap items-center gap-2">
          {TIMELINE_STEPS.map((label, i) => (
            <li key={label} className="flex items-center gap-2">
              <span
                aria-current={i === currentIndex ? "step" : undefined}
                className={cn(
                  "inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-xs font-medium",
                  reached[i]
                    ? "border-success/25 bg-success-subtle text-success dark:border-success/25 dark:bg-success-subtle dark:text-success"
                    : "bg-muted/40 text-muted-foreground"
                )}
              >
                {reached[i] && <Check className="h-3 w-3" aria-hidden />}
                {label}
                {dates[i] && <span className="font-normal opacity-80">{fmtDate(dates[i])}</span>}
              </span>
              {i < TIMELINE_STEPS.length - 1 && <span className="h-px w-4 bg-border" aria-hidden />}
            </li>
          ))}
        </ol>
        <StatusBadge value={record.status} />
      </div>
      {record.status === "EXPIRED" && (
        <p className="mt-2 text-xs text-muted-foreground">
          The invite expired {record.inviteExpiresAt ? fmtDateTime(record.inviteExpiresAt) : ""} — re-invite to mint a
          fresh token.
        </p>
      )}
      {record.linkedEmployeeId && (
        <p className="mt-2 text-xs text-muted-foreground">
          Converted to employee <span className="font-medium text-foreground">{record.linkedEmployeeId}</span>
          {record.convertedAt ? ` on ${fmtDateTime(record.convertedAt)}` : ""}.
        </p>
      )}
    </div>
  );
}

export function PreboardingDetailDialog({
  record: summary,
  open,
  onOpenChange,
  onIssuedInvite,
}: {
  record: PreboardingDto | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onIssuedInvite: (issued: IssuedInvite) => void;
}) {
  const qc = useQueryClient();
  const recordId = summary?.id ?? null;
  const [submitOpen, setSubmitOpen] = useState(false);
  const [flagOpen, setFlagOpen] = useState(false);
  const [resolving, setResolving] = useState<FieldReviewDto | null>(null);
  const [confirming, setConfirming] = useState<"verify" | "convert" | "reinvite" | null>(null);

  const detail = useQuery({
    queryKey: ["lifecycle", "preboarding", "detail", recordId],
    queryFn: async () => {
      if (!recordId) throw new Error("No preboarding record selected.");
      return api.get<DetailResponse>(`${PREBOARDING_URL}/${recordId}`);
    },
    enabled: open && Boolean(recordId),
  });
  const refetchDetail = detail.refetch;
  const handleRetry = useCallback(() => {
    void refetchDetail();
  }, [refetchDetail]);

  const invalidate = useCallback(() => {
    void qc.invalidateQueries({ queryKey: ["lifecycle", "preboarding"] });
  }, [qc]);

  const record = detail.data?.record ?? null;
  const reviews = detail.data?.reviews ?? [];
  const openReviews = reviews.filter((r) => r.status === "OPEN");

  const submit = useMutation({
    mutationFn: (form: PreboardingSubmitForm) => {
      if (!recordId) throw new Error("No preboarding record selected.");
      return api.post(`${PREBOARDING_URL}/${recordId}/submit`, {
        inviteToken: form.inviteToken.trim() || null,
        firstName: form.firstName.trim() || null,
        lastName: form.lastName.trim() || null,
        email: form.email.trim() || null,
        phone: form.phone.trim() || null,
        dateOfBirth: form.dateOfBirth || null,
        gender: form.gender.trim() || null,
        address: form.address.trim() || null,
        city: form.city.trim() || null,
        state: form.state.trim() || null,
        pincode: form.pincode.trim() || null,
        emergencyContactName: form.emergencyContactName.trim() || null,
        emergencyContactPhone: form.emergencyContactPhone.trim() || null,
        departmentId: form.departmentId.trim() || null,
        designationId: form.designationId.trim() || null,
        managerId: form.managerId.trim() || null,
        locationId: form.locationId.trim() || null,
        employmentType: form.employmentType || null,
        joiningDate: form.joiningDate || null,
        salaryMonthly: form.salaryMonthly ? Number(form.salaryMonthly) : null,
        bankName: form.bankName.trim() || null,
        bankAccountNumber: form.bankAccountNumber.trim() || null,
        ifscCode: form.ifscCode.trim() || null,
        pan: form.pan.trim() || null,
        uan: form.uan.trim() || null,
        esiNumber: form.esiNumber.trim() || null,
        pfNumber: form.pfNumber.trim() || null,
        bgvStatus: form.bgvStatus || null,
        updatedFields: form.updatedFields.length > 0 ? form.updatedFields : null,
        candidateResponse: form.candidateResponse.trim() || null,
      });
    },
    onSuccess: () => {
      toast.success("Submission saved.");
      setSubmitOpen(false);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const flag = useMutation({
    mutationFn: (form: { fieldName: string; comment: string }) => {
      if (!recordId) throw new Error("No preboarding record selected.");
      return api.post(`${PREBOARDING_URL}/${recordId}/flag-field`, {
        fieldName: form.fieldName,
        comment: form.comment.trim(),
      });
    },
    onSuccess: () => {
      toast.success("Field flagged for correction.");
      setFlagOpen(false);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const resolve = useMutation({
    mutationFn: ({ reviewId, form }: { reviewId: string; form: ResolveReviewForm }) =>
      api.post(`${PREBOARDING_URL}/reviews/${reviewId}/resolve`, {
        comment: form.comment.trim() || null,
      }),
    onSuccess: () => {
      toast.success("Review resolved.");
      setResolving(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const verify = useMutation({
    mutationFn: () => {
      if (!recordId) throw new Error("No preboarding record selected.");
      return api.post(`${PREBOARDING_URL}/${recordId}/verify`, {});
    },
    onSuccess: () => {
      toast.success("Preboarding verified — ready to convert.");
      setConfirming(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const convert = useMutation({
    mutationFn: () => {
      if (!recordId) throw new Error("No preboarding record selected.");
      return api.post(`${PREBOARDING_URL}/${recordId}/convert`, {});
    },
    onSuccess: () => {
      toast.success("Converted — employee created and onboarding checklist seeded.");
      setConfirming(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const reinvite = useMutation({
    mutationFn: async (): Promise<IssuedInvite> => {
      if (!recordId) throw new Error("No preboarding record selected.");
      const res = await api.post<{ record: PreboardingDto; inviteToken: string }>(
        `${PREBOARDING_URL}/${recordId}/reinvite`,
        {}
      );
      return { record: res.record, inviteToken: res.inviteToken };
    },
    onSuccess: (issued) => {
      setConfirming(null);
      invalidate();
      // Show-once token: hand to the tab, which owns the token dialog.
      onIssuedInvite(issued);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const fullName = record ? `${record.firstName ?? ""} ${record.lastName ?? ""}`.trim() : "";
  const canSubmit = record?.status === "INVITED" || record?.status === "SUBMITTED";
  const canFlag = record?.status === "SUBMITTED";
  const canVerify = record?.status === "SUBMITTED" && (record.openReviewCount ?? 0) === 0;
  const canConvert = record?.status === "VERIFIED";
  const canReinvite =
    record != null && record.status !== "VERIFIED" && record.status !== "CONVERTED";

  return (
    <>
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent className="sm:max-w-3xl">
          <DialogHeader>
            <DialogTitle>{fullName || summary?.firstName || "Preboarding record"}</DialogTitle>
            <DialogDescription>
              {record
                ? `${record.email ?? "—"}${record.phone ? ` · ${record.phone}` : ""} · joined ${fmtDate(record.joiningDate)}`
                : "Preboarding record details"}
            </DialogDescription>
          </DialogHeader>

          <div className="flex flex-wrap items-center gap-2">
            {canSubmit && (
              <Button size="sm" onClick={() => setSubmitOpen(true)}>
                <Pencil className="mr-1.5 h-3.5 w-3.5" /> {record?.status === "SUBMITTED" ? "Edit submission" : "Record submission"}
              </Button>
            )}
            {canFlag && (
              <Button size="sm" variant="outline" onClick={() => setFlagOpen(true)}>
                <Flag className="mr-1.5 h-3.5 w-3.5" /> Flag field
              </Button>
            )}
            {record?.status === "SUBMITTED" && (
              <Button size="sm" variant="outline" disabled={!canVerify} onClick={() => setConfirming("verify")}>
                <ShieldCheck className="mr-1.5 h-3.5 w-3.5" /> Verify
              </Button>
            )}
            {canConvert && (
              <Button size="sm" onClick={() => setConfirming("convert")}>
                <UserCheck className="mr-1.5 h-3.5 w-3.5" /> Convert to employee
              </Button>
            )}
            {canReinvite && (
              <Button size="sm" variant="ghost" onClick={() => setConfirming("reinvite")}>
                <KeyRound className="mr-1.5 h-3.5 w-3.5" /> Re-invite
              </Button>
            )}
          </div>
          {record?.status === "SUBMITTED" && (record.openReviewCount ?? 0) > 0 && (
            <p className="-mt-2 text-xs text-muted-foreground">
              Verify is blocked until {record.openReviewCount} open field review{record.openReviewCount === 1 ? " is" : "s are"} resolved.
            </p>
          )}

          {detail.isLoading ? (
            <div className="space-y-3">
              {Array.from({ length: 6 }).map((_, i) => (
                <Skeleton key={i} className="h-5 w-full" />
              ))}
            </div>
          ) : detail.isError ? (
            <InlineErrorMessage message={detail.error.message} error={detail.error} onRetry={handleRetry} />
          ) : record ? (
            <div className="max-h-[62vh] space-y-5 overflow-y-auto pr-1">
              <StatusTimeline record={record} />

              <Section title="Personal">
                <DetailField label="Full name" value={`${record.firstName ?? ""} ${record.lastName ?? ""}`.trim() || "—"} />
                <DetailField label="Email" value={record.email ?? "—"} />
                <DetailField label="Phone" value={record.phone ?? "—"} />
                <DetailField label="Date of birth" value={fmtDate(record.dateOfBirth)} />
                <DetailField label="Gender" value={record.gender ?? "—"} />
                <DetailField label="Candidate ref" value={record.candidateRef ?? "—"} />
              </Section>

              <Section title="Address & emergency contact">
                <DetailField label="Address" value={record.address ?? "—"} />
                <DetailField label="City" value={record.city ?? "—"} />
                <DetailField label="State" value={record.state ?? "—"} />
                <DetailField label="PIN code" value={record.pincode ?? "—"} />
                <DetailField label="Country" value={record.country ?? "—"} />
                <DetailField label="Emergency contact" value={record.emergencyContactName ?? "—"} />
                <DetailField label="Emergency phone" value={record.emergencyContactPhone ?? "—"} />
              </Section>

              <Section title="Role & joining">
                <DetailField label="Department ID" value={record.departmentId ?? "—"} />
                <DetailField label="Designation ID" value={record.designationId ?? "—"} />
                <DetailField label="Location ID" value={record.locationId ?? "—"} />
                <DetailField label="Employment type" value={(record.employmentType ?? "—").replace(/_/g, " ")} />
                <DetailField label="Joining date" value={fmtDate(record.joiningDate)} />
                <DetailField label="Monthly salary" value={record.salaryMonthly != null ? inr(record.salaryMonthly) : "—"} />
                <DetailField label="HR partner" value={record.hrPartner ?? "—"} />
                <DetailField label="Invite expires" value={fmtDateTime(record.inviteExpiresAt)} />
              </Section>

              <Section title="Bank, tax & BGV">
                <DetailField label="Bank" value={record.bankName ?? "—"} />
                <DetailField label="Account (masked)" value={maskLast4(record.bankAccountLast4)} />
                <DetailField label="IFSC" value={record.ifscCode ?? "—"} />
                <DetailField label="PAN (masked)" value={maskLast4(record.panLast4)} />
                <div>
                  <dt className="text-xs text-muted-foreground">BGV status</dt>
                  <dd className="mt-0.5">
                    {record.bgvStatus ? <StatusBadge value={record.bgvStatus} /> : <span className="text-sm">—</span>}
                  </dd>
                </div>
              </Section>
              <p className="text-xs text-muted-foreground">
                Full bank account and PAN numbers are never returned by the API — only masked last-4 values. UAN / ESI /
                PF numbers are captured on submission but likewise not returned.
              </p>

              <div>
                <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
                  Field reviews ({openReviews.length} open)
                </p>
                {reviews.length === 0 ? (
                  <p className="mt-2 text-sm text-muted-foreground">No field reviews raised on this record.</p>
                ) : (
                  <ul className="mt-2 space-y-2">
                    {reviews.map((r) => (
                      <li key={r.id} className="rounded-md border px-3 py-2.5 text-sm">
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <span className="flex items-center gap-2">
                            <span className="font-medium">{flagableFieldLabel(r.fieldName)}</span>
                            <Badge
                              variant="outline"
                              className={cn(
                                "font-medium",
                                r.status === "OPEN"
                                  ? "border-warning/30 bg-warning-subtle text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning"
                                  : "border-success/25 bg-success-subtle text-success dark:border-success/25 dark:bg-success-subtle dark:text-success"
                              )}
                            >
                              {r.status === "OPEN" ? "Open" : "Resolved"}
                            </Badge>
                          </span>
                          {r.status === "OPEN" && (
                            <Button variant="outline" size="sm" onClick={() => setResolving(r)}>
                              Resolve
                            </Button>
                          )}
                        </div>
                        <p className="mt-1.5">{r.comment}</p>
                        <p className="mt-1 text-xs text-muted-foreground">
                          Raised by {r.raisedBy ?? "—"} · {fmtDateTime(r.raisedAt)}
                        </p>
                        {r.candidateResponse && (
                          <p className="mt-1.5 rounded bg-muted/40 px-2 py-1.5 text-xs">
                            <span className="font-medium">Candidate response: </span>
                            {r.candidateResponse}
                          </p>
                        )}
                        {r.resolutionNote && (
                          <p className="mt-1.5 text-xs text-muted-foreground">
                            <span className="font-medium text-foreground">Resolution: </span>
                            {r.resolutionNote}
                            {r.resolvedBy ? ` — ${r.resolvedBy}` : ""}
                            {r.resolvedAt ? ` · ${fmtDateTime(r.resolvedAt)}` : ""}
                          </p>
                        )}
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </div>
          ) : null}

          <DialogFooter>
            <Button variant="outline" onClick={() => onOpenChange(false)}>
              Close
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <PreboardingSubmitDialog
        record={record ?? summary}
        openReviews={openReviews}
        open={submitOpen}
        onOpenChange={setSubmitOpen}
        loading={submit.isPending}
        onSubmit={(form) => submit.mutate(form)}
      />

      <FlagFieldDialog
        open={flagOpen}
        onOpenChange={setFlagOpen}
        loading={flag.isPending}
        openFieldNames={openReviews.map((r) => r.fieldName)}
        onSubmit={(form) => flag.mutate(form)}
      />

      <ResolveReviewDialog
        review={resolving}
        open={Boolean(resolving)}
        onOpenChange={(o) => !o && setResolving(null)}
        loading={resolve.isPending}
        onSubmit={(form) => resolving && resolve.mutate({ reviewId: resolving.id, form })}
      />

      <ConfirmDialog
        open={confirming === "verify"}
        onOpenChange={(o) => !o && setConfirming(null)}
        title={`Verify ${fullName || "this candidate"}?`}
        description="Marks the submission verified. Conversion to an employee record becomes available next; open field reviews would block this."
        confirmLabel="Verify"
        onConfirm={async () => {
          await verify.mutateAsync();
        }}
      />

      <ConfirmDialog
        open={confirming === "convert"}
        onOpenChange={(o) => !o && setConfirming(null)}
        title={`Convert ${fullName || "this candidate"} to an employee?`}
        description="Creates the employee record from the verified preboarding data and seeds their onboarding checklist from active templates. This cannot be undone here."
        confirmLabel="Convert to employee"
        onConfirm={async () => {
          await convert.mutateAsync();
        }}
      />

      <ConfirmDialog
        open={confirming === "reinvite"}
        onOpenChange={(o) => !o && setConfirming(null)}
        title={`Re-invite ${fullName || "this candidate"}?`}
        description="Mints a fresh invite token (the old one stops working) and resets the 7-day expiry. The new token is shown once, right after."
        confirmLabel="Re-invite"
        onConfirm={async () => {
          await reinvite.mutateAsync();
        }}
      />
    </>
  );
}
