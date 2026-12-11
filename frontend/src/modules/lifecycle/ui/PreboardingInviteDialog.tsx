"use client";

// WorkZen HR — Onboarding & Exit: preboarding invite dialog (V14). Mints an
// expiring invite token; the raw token is returned ONCE by the API and
// shown in the show-once token dialog (only its SHA-256 hash is stored).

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

export interface PreboardingInviteForm {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  candidateRef: string;
  hrPartner: string;
  expiresInDays: string;
}

const EMPTY_FORM: PreboardingInviteForm = {
  firstName: "",
  lastName: "",
  email: "",
  phone: "",
  candidateRef: "",
  hrPartner: "",
  expiresInDays: "7",
};

export function PreboardingInviteDialog({
  open,
  onOpenChange,
  loading,
  onSubmit,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSubmit: (form: PreboardingInviteForm) => void;
}) {
  const [form, setForm] = useState<PreboardingInviteForm>(EMPTY_FORM);

  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm(EMPTY_FORM);
  }

  const days = Number(form.expiresInDays);
  const valid = form.firstName.trim().length > 0 && Number.isInteger(days) && days >= 1 && days <= 30;

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Invite candidate to preboarding</DialogTitle>
          <DialogDescription>
            Creates the preboarding record and mints a one-time invite token. You will see the raw token exactly once —
            copy it and share it with the candidate yourself.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="invite-first">First name</Label>
              <Input
                id="invite-first"
                value={form.firstName}
                onChange={(e) => setForm({ ...form, firstName: e.target.value })}
                placeholder="e.g. Priya"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="invite-last">Last name</Label>
              <Input
                id="invite-last"
                value={form.lastName}
                onChange={(e) => setForm({ ...form, lastName: e.target.value })}
                placeholder="e.g. Sharma"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="invite-email">Email</Label>
              <Input
                id="invite-email"
                type="email"
                value={form.email}
                onChange={(e) => setForm({ ...form, email: e.target.value })}
                placeholder="candidate@example.com"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="invite-phone">Phone</Label>
              <Input
                id="invite-phone"
                value={form.phone}
                onChange={(e) => setForm({ ...form, phone: e.target.value })}
                placeholder="+91 …"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="invite-ref">Candidate ref (optional)</Label>
              <Input
                id="invite-ref"
                value={form.candidateRef}
                onChange={(e) => setForm({ ...form, candidateRef: e.target.value })}
                placeholder="ATS / requisition reference"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="invite-partner">HR partner (optional)</Label>
              <Input
                id="invite-partner"
                value={form.hrPartner}
                onChange={(e) => setForm({ ...form, hrPartner: e.target.value })}
                placeholder="Defaults to you"
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="invite-days">Invite valid for (days)</Label>
            <Input
              id="invite-days"
              type="number"
              min={1}
              max={30}
              step={1}
              className="tabular-nums"
              value={form.expiresInDays}
              onChange={(e) => setForm({ ...form, expiresInDays: e.target.value })}
            />
            <p className="text-xs text-muted-foreground">1–30 days (default 7). After expiry the record reads Expired until re-invited.</p>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSubmit(form)}>
            Send invite
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
