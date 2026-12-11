"use client";

// WorkZen HR — Onboarding & Exit: record-candidate-response dialog (V14).
// The candidate's accept/decline is recorded by HR (the public token
// endpoint is a separate slice); only a live SENT offer can be responded to.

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
import { Label } from "@/components/ui/label";
import { RadioGroup, RadioGroupItem } from "@/components/ui/radio-group";
import { Textarea } from "@/components/ui/textarea";
import type { OfferDto } from "./lifecycle-v14-types";

export interface OfferRespondForm {
  action: "ACCEPT" | "DECLINE";
  note: string;
}

export function OfferRespondDialog({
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
  onSubmit: (form: OfferRespondForm) => void;
}) {
  const [form, setForm] = useState<OfferRespondForm>({ action: "ACCEPT", note: "" });

  const seedKey = open ? (offer?.id ?? null) : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm({ action: "ACCEPT", note: "" });
  }

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Record candidate response</DialogTitle>
          <DialogDescription>
            {offer
              ? `Record what ${offer.candidateName ?? offer.candidateEmail ?? "the candidate"} decided for this sent offer.`
              : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-2">
            <Label>Response</Label>
            <RadioGroup
              value={form.action}
              onValueChange={(v) => setForm({ ...form, action: v as OfferRespondForm["action"] })}
              className="grid grid-cols-2 gap-2"
            >
              <label className="flex cursor-pointer items-center gap-2 rounded-md border px-3 py-2.5 text-sm font-medium has-[:checked]:border-success/25 has-[:checked]:bg-success-subtle has-[:checked]:text-success dark:has-[:checked]:bg-success-subtle dark:has-[:checked]:text-success">
                <RadioGroupItem value="ACCEPT" id="resp-accept" /> Accepted
              </label>
              <label className="flex cursor-pointer items-center gap-2 rounded-md border px-3 py-2.5 text-sm font-medium has-[:checked]:border-danger/25 has-[:checked]:bg-danger-subtle has-[:checked]:text-danger dark:has-[:checked]:bg-danger-subtle dark:has-[:checked]:text-danger">
                <RadioGroupItem value="DECLINE" id="resp-decline" /> Declined
              </label>
            </RadioGroup>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="resp-note">Note (optional)</Label>
            <Textarea
              id="resp-note"
              rows={3}
              maxLength={1000}
              value={form.note}
              onChange={(e) => setForm({ ...form, note: e.target.value })}
              placeholder="e.g. Accepted over email on 12 Dec; joining date confirmed."
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} onClick={() => onSubmit(form)}>
            Record response
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
