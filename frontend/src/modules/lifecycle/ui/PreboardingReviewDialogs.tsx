"use client";

// WorkZen HR — Onboarding & Exit: preboarding field-review dialogs (V14).
// Flag: HR raises a correction request on one submitted field (backend
// allowlist FLAGABLE_FIELDS; one OPEN review per field). Resolve: HR closes
// an OPEN review with an optional resolution note, after the candidate's
// response (stored on resubmit) has been checked.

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
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import {
  FLAGABLE_FIELDS,
  flagableFieldLabel,
  type FieldReviewDto,
} from "./lifecycle-v14-types";

export interface FlagFieldForm {
  fieldName: string;
  comment: string;
}

export function FlagFieldDialog({
  open,
  onOpenChange,
  loading,
  openFieldNames,
  onSubmit,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  /** Fields that already have an OPEN review — excluded from the picker. */
  openFieldNames: string[];
  onSubmit: (form: FlagFieldForm) => void;
}) {
  const [form, setForm] = useState<FlagFieldForm>({ fieldName: "", comment: "" });

  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm({ fieldName: "", comment: "" });
  }

  const valid = form.fieldName !== "" && form.comment.trim().length > 0;
  const available = FLAGABLE_FIELDS.filter((f) => !openFieldNames.includes(f.value));

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Flag field for correction</DialogTitle>
          <DialogDescription>
            Raises an OPEN review on one submitted field. The candidate corrects it on resubmission; verify stays
            blocked while any review is open.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="flag-field">Field</Label>
            <Select value={form.fieldName} onValueChange={(v) => setForm({ ...form, fieldName: v })}>
              <SelectTrigger id="flag-field" className="w-full">
                <SelectValue placeholder="Pick a field" />
              </SelectTrigger>
              <SelectContent>
                {available.map((f) => (
                  <SelectItem key={f.value} value={f.value}>
                    {f.label}
                  </SelectItem>
                ))}
                {available.length === 0 && (
                  <div className="px-3 py-2 text-sm text-muted-foreground">Every flaggable field already has an open review.</div>
                )}
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">
              Only backend-allowlisted payload fields can be flagged (personal, address, role IDs, bank/tax, BGV).
            </p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="flag-comment">What needs correcting</Label>
            <Textarea
              id="flag-comment"
              rows={3}
              maxLength={1000}
              value={form.comment}
              onChange={(e) => setForm({ ...form, comment: e.target.value })}
              placeholder="e.g. PAN looks transposed — please re-check digits 3–5."
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSubmit(form)}>
            Flag field
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

export interface ResolveReviewForm {
  comment: string;
}

export function ResolveReviewDialog({
  review,
  open,
  onOpenChange,
  loading,
  onSubmit,
}: {
  review: FieldReviewDto | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSubmit: (form: ResolveReviewForm) => void;
}) {
  const [form, setForm] = useState<ResolveReviewForm>({ comment: "" });

  const seedKey = open ? (review?.id ?? null) : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm({ comment: "" });
  }

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Resolve field review</DialogTitle>
          <DialogDescription>
            {review
              ? `${flagableFieldLabel(review.fieldName)} — “${review.comment}”`
              : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          {review?.candidateResponse && (
            <div className="rounded-md border bg-muted/30 px-3 py-2.5 text-sm">
              <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Candidate response</p>
              <p className="mt-1">{review.candidateResponse}</p>
            </div>
          )}
          <div className="space-y-1.5">
            <Label htmlFor="resolve-note">Resolution note (optional)</Label>
            <Textarea
              id="resolve-note"
              rows={3}
              maxLength={1000}
              value={form.comment}
              onChange={(e) => setForm({ ...form, comment: e.target.value })}
              placeholder="e.g. Corrected PAN verified against document; closing."
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} onClick={() => onSubmit(form)}>
            Resolve review
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
