"use client";

// WorkZen HR — Onboarding & Exit: send-offer dialog (V14). Sending a DRAFT
// stamps its expiry: explicit expiresAt wins, else validityDays from now
// (default 14, backend range 1–90).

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
import type { OfferDto } from "./lifecycle-v14-types";

export interface OfferSendForm {
  validityDays: string;
}

export function OfferSendDialog({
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
  onSubmit: (form: OfferSendForm) => void;
}) {
  const [form, setForm] = useState<OfferSendForm>({ validityDays: "14" });

  const seedKey = open ? (offer?.id ?? null) : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm({ validityDays: "14" });
  }

  const days = Number(form.validityDays);
  const valid = Number.isInteger(days) && days >= 1 && days <= 90;

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Send offer</DialogTitle>
          <DialogDescription>
            {offer
              ? `Sends the draft offer to ${offer.candidateName ?? offer.candidateEmail ?? "the candidate"}. It can no longer be sent again — withdraw or regenerate to change it.`
              : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-1.5">
          <Label htmlFor="offer-validity">Valid for (days)</Label>
          <Input
            id="offer-validity"
            type="number"
            min={1}
            max={90}
            step={1}
            className="tabular-nums"
            value={form.validityDays}
            onChange={(e) => setForm({ ...form, validityDays: e.target.value })}
          />
          <p className="text-xs text-muted-foreground">
            1–90 days from now (default 14). The expiry is stamped when the offer is sent; past it, the offer reads
            EXPIRED.
          </p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSubmit(form)}>
            Send offer
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
