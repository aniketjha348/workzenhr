"use client";

// WorkZen HR — Onboarding & Exit: create-offer dialog (V14). Creates a DRAFT
// offer from a documents letter template; the backend freezes a template
// snapshot (LetterTemplateSnapshotPort) so no snapshot text is sent here.

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import type { LetterTemplateDTO } from "@/modules/documents/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { LETTER_TEMPLATES_URL, PAY_SCHEDULE_OPTIONS } from "./lifecycle-v14-types";

export interface OfferCreateForm {
  candidateName: string;
  candidateEmail: string;
  candidateRef: string;
  jobTitle: string;
  templateId: string;
  compSummary: string;
  compDetail: string;
  payScheduleType: string;
  payScheduleAmount: string;
  currency: string;
  joiningDate: string;
  expiresAt: string; // datetime-local value, converted to ISO on submit
}

const EMPTY_FORM: OfferCreateForm = {
  candidateName: "",
  candidateEmail: "",
  candidateRef: "",
  jobTitle: "",
  templateId: "",
  compSummary: "",
  compDetail: "",
  payScheduleType: "MONTHLY",
  payScheduleAmount: "",
  currency: "INR",
  joiningDate: "",
  expiresAt: "",
};

export function OfferCreateDialog({
  open,
  onOpenChange,
  loading,
  onSubmit,
  initial,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSubmit: (form: OfferCreateForm) => void;
  /** Prefilled fields when the dialog is opened from a candidate record. */
  initial?: Partial<OfferCreateForm>;
}) {
  const [form, setForm] = useState<OfferCreateForm>(EMPTY_FORM);

  // Re-seed whenever the dialog opens or the caller's defaults change
  // (guarded render-phase reset).
  const seedKey = open ? JSON.stringify(initial ?? null) : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm({ ...EMPTY_FORM, ...initial });
  }

  // Letter templates power the template picker when the documents list is
  // readable; otherwise the dialog falls back to a free-text template ID
  // (the backend accepts templateId verbatim either way).
  const templates = useQuery({
    queryKey: ["lifecycle", "offers", "letter-templates"],
    queryFn: () => api.get<{ rows: LetterTemplateDTO[] }>(LETTER_TEMPLATES_URL),
    enabled: open,
  });
  const templateRows = templates.data?.rows ?? [];
  const showTemplateSelect = !templates.isError && (templates.isLoading || templateRows.length > 0);

  const valid = form.candidateName.trim().length > 0;

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Create offer</DialogTitle>
          <DialogDescription>
            Creates a DRAFT offer from a letter template. Send it to move it to the candidate; responses are recorded
            by HR.
          </DialogDescription>
        </DialogHeader>
        <div className="max-h-[65vh] space-y-4 overflow-y-auto pr-1">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="offer-name">Candidate name</Label>
              <Input
                id="offer-name"
                value={form.candidateName}
                onChange={(e) => setForm({ ...form, candidateName: e.target.value })}
                placeholder="e.g. Priya Sharma"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="offer-email">Candidate email</Label>
              <Input
                id="offer-email"
                type="email"
                value={form.candidateEmail}
                onChange={(e) => setForm({ ...form, candidateEmail: e.target.value })}
                placeholder="candidate@example.com"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="offer-job">Job title</Label>
              <Input
                id="offer-job"
                value={form.jobTitle}
                onChange={(e) => setForm({ ...form, jobTitle: e.target.value })}
                placeholder="e.g. Frontend Engineer"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="offer-ref">Candidate ref (optional)</Label>
              <Input
                id="offer-ref"
                value={form.candidateRef}
                onChange={(e) => setForm({ ...form, candidateRef: e.target.value })}
                placeholder="ATS / requisition reference"
              />
            </div>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="offer-template">Letter template</Label>
            {showTemplateSelect ? (
              <Select value={form.templateId} onValueChange={(v) => setForm({ ...form, templateId: v })}>
                <SelectTrigger id="offer-template" className="w-full">
                  <SelectValue
                    placeholder={templates.isLoading ? "Loading letter templates…" : "Pick a letter template"}
                  />
                </SelectTrigger>
                <SelectContent>
                  {templateRows.map((t) => (
                    <SelectItem key={t.id} value={t.id}>
                      {t.name} · {t.kind}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            ) : (
              <Input
                id="offer-template"
                value={form.templateId}
                onChange={(e) => setForm({ ...form, templateId: e.target.value })}
                placeholder="Letter template ID"
              />
            )}
            <p className="text-xs text-muted-foreground">
              The template snapshot is frozen onto the offer when it is created.{" "}
              {templates.isError
                ? "Letter templates could not be loaded — enter the template ID directly."
                : "Manage templates under Documents → Letters."}
            </p>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="offer-comp-summary">Compensation summary</Label>
            <Input
              id="offer-comp-summary"
              value={form.compSummary}
              onChange={(e) => setForm({ ...form, compSummary: e.target.value })}
              placeholder="e.g. ₹9.6 LPA CTC — shown on the offer register"
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="offer-comp-detail">Compensation detail (optional)</Label>
            <Textarea
              id="offer-comp-detail"
              rows={3}
              value={form.compDetail}
              onChange={(e) => setForm({ ...form, compDetail: e.target.value })}
              placeholder="Component-wise breakup, joining bonus, notice terms…"
            />
          </div>

          <div className="grid gap-4 sm:grid-cols-3">
            <div className="space-y-1.5">
              <Label htmlFor="offer-pay-type">Pay schedule</Label>
              <Select
                value={form.payScheduleType}
                onValueChange={(v) => setForm({ ...form, payScheduleType: v })}
              >
                <SelectTrigger id="offer-pay-type" className="w-full">
                  <SelectValue placeholder="Pick a schedule" />
                </SelectTrigger>
                <SelectContent>
                  {PAY_SCHEDULE_OPTIONS.map((o) => (
                    <SelectItem key={o.value} value={o.value}>
                      {o.label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="offer-pay-amount">Amount</Label>
              <Input
                id="offer-pay-amount"
                type="number"
                min="0"
                step="any"
                className="tabular-nums"
                value={form.payScheduleAmount}
                onChange={(e) => setForm({ ...form, payScheduleAmount: e.target.value })}
                placeholder="50000"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="offer-currency">Currency</Label>
              <Input
                id="offer-currency"
                maxLength={8}
                value={form.currency}
                onChange={(e) => setForm({ ...form, currency: e.target.value })}
              />
            </div>
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="offer-joining">Joining date</Label>
              <Input
                id="offer-joining"
                type="date"
                value={form.joiningDate}
                onChange={(e) => setForm({ ...form, joiningDate: e.target.value })}
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="offer-expires">Expires at (optional)</Label>
              <Input
                id="offer-expires"
                type="datetime-local"
                value={form.expiresAt}
                onChange={(e) => setForm({ ...form, expiresAt: e.target.value })}
              />
              <p className="text-xs text-muted-foreground">Applied when the offer is sent; otherwise validity days apply.</p>
            </div>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSubmit(form)}>
            Create draft
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
