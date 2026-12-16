"use client";

// WorkZen HR — Onboarding & Exit: regenerate-offer dialog (V14). Creates a
// NEW draft linked to the source via supersedesId; non-empty fields
// override the copied values, empty fields keep the source values. An
// ACCEPTED offer cannot be regenerated (backend refuses).

import { useState } from "react";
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
import { PAY_SCHEDULE_OPTIONS, type OfferDto } from "./lifecycle-v14-types";

export interface OfferRegenerateForm {
  candidateEmail: string;
  compSummary: string;
  compDetail: string;
  payScheduleType: string; // "" = keep source
  payScheduleAmount: string;
  joiningDate: string;
  expiresAt: string; // datetime-local, converted to ISO on submit
}

function seedFrom(offer: OfferDto): OfferRegenerateForm {
  return {
    candidateEmail: offer.candidateEmail ?? "",
    compSummary: offer.compSummary ?? "",
    compDetail: offer.compDetail ?? "",
    payScheduleType: offer.payScheduleType ?? "",
    payScheduleAmount: offer.payScheduleAmount != null ? String(offer.payScheduleAmount) : "",
    joiningDate: offer.joiningDate ?? "",
    expiresAt: "",
  };
}

export function OfferRegenerateDialog({
  offer,
  open,
  onOpenChange,
  loading,
  onSubmit,
}: {
  offer: OfferDto | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSubmit: (form: OfferRegenerateForm) => void;
}) {
  const [form, setForm] = useState<OfferRegenerateForm>({
    candidateEmail: "",
    compSummary: "",
    compDetail: "",
    payScheduleType: "",
    payScheduleAmount: "",
    joiningDate: "",
    expiresAt: "",
  });

  const seedKey = open ? (offer?.id ?? null) : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null && offer) setForm(seedFrom(offer));
  }

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Regenerate offer</DialogTitle>
          <DialogDescription>
            Creates a new DRAFT copied from this offer
            {offer ? ` for ${offer.candidateName ?? offer.candidateEmail ?? "the candidate"}` : ""}. Clear a field to
            keep the source value; the source moves to Withdrawn when it is still live.
          </DialogDescription>
        </DialogHeader>
        <div className="max-h-[65vh] space-y-4 overflow-y-auto pr-1">
          <div className="space-y-1.5">
            <Label htmlFor="regen-email">Candidate email</Label>
            <Input
              id="regen-email"
              type="email"
              value={form.candidateEmail}
              onChange={(e) => setForm({ ...form, candidateEmail: e.target.value })}
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="regen-summary">Compensation summary</Label>
            <Input
              id="regen-summary"
              value={form.compSummary}
              onChange={(e) => setForm({ ...form, compSummary: e.target.value })}
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="regen-detail">Compensation detail</Label>
            <Textarea
              id="regen-detail"
              rows={3}
              value={form.compDetail}
              onChange={(e) => setForm({ ...form, compDetail: e.target.value })}
            />
          </div>
          <div className="grid gap-4 sm:grid-cols-3">
            <div className="space-y-1.5">
              <Label htmlFor="regen-pay-type">Pay schedule</Label>
              <Select value={form.payScheduleType} onValueChange={(v) => setForm({ ...form, payScheduleType: v })}>
                <SelectTrigger id="regen-pay-type" className="w-full">
                  <SelectValue placeholder="Keep source" />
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
              <Label htmlFor="regen-pay-amount">Amount</Label>
              <Input
                id="regen-pay-amount"
                type="number"
                min="0"
                step="any"
                className="tabular-nums"
                value={form.payScheduleAmount}
                onChange={(e) => setForm({ ...form, payScheduleAmount: e.target.value })}
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="regen-joining">Joining date</Label>
              <Input
                id="regen-joining"
                type="date"
                value={form.joiningDate}
                onChange={(e) => setForm({ ...form, joiningDate: e.target.value })}
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="regen-expires">Expires at (optional override)</Label>
            <Input
              id="regen-expires"
              type="datetime-local"
              value={form.expiresAt}
              onChange={(e) => setForm({ ...form, expiresAt: e.target.value })}
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} onClick={() => onSubmit(form)}>
            Regenerate draft
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
