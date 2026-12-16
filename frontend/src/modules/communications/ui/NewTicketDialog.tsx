"use client";

// Raise-a-ticket dialog. Split from `helpdesk-bits.tsx` per plan section 6 (Wave 4).
import { useState } from "react";
import { statusLabel } from "@/shared/utils/format";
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
import { CATEGORY_LABELS, TICKET_CATEGORIES } from "./helpdesk-constants";

// ---------- Raise a ticket ----------

export interface TicketForm {
  subject: string;
  category: string;
  priority: string;
  body: string;
}

const EMPTY_TICKET_FORM: TicketForm = { subject: "", category: "GENERAL", priority: "NORMAL", body: "" };

export function NewTicketDialog({
  open,
  onOpenChange,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSave: (form: TicketForm) => void;
}) {
  const [form, setForm] = useState<TicketForm>(EMPTY_TICKET_FORM);

  // Re-seed whenever the dialog opens — guarded render-phase reset (mirrors
  // the expenses claim form), not an effect.
  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm(EMPTY_TICKET_FORM);
  }

  const subject = form.subject.trim();
  const detail = form.body.trim();
  const valid = subject.length >= 3 && subject.length <= 140 && detail.length >= 5 && detail.length <= 2000;

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Raise a ticket</DialogTitle>
          <DialogDescription>The helpdesk team is notified as soon as you submit.</DialogDescription>
        </DialogHeader>
        <form
          className="space-y-4"
          onSubmit={(e) => {
            e.preventDefault();
            if (valid && !loading) onSave(form);
          }}
        >
          <div className="space-y-1.5">
            <Label htmlFor="ticket-subject">Subject <span aria-hidden="true" className="text-destructive">*</span></Label>
            <Input
              id="ticket-subject"
              required
              aria-required="true"
              value={form.subject}
              maxLength={140}
              onChange={(e) => setForm({ ...form, subject: e.target.value })}
              placeholder="e.g. Payslip for March is missing overtime"
            />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="ticket-category">Category</Label>
              <Select value={form.category} onValueChange={(v) => setForm({ ...form, category: v })}>
                <SelectTrigger id="ticket-category" className="w-full">
                  <SelectValue placeholder="Pick a category" />
                </SelectTrigger>
                <SelectContent>
                  {TICKET_CATEGORIES.map((c) => (
                    <SelectItem key={c} value={c}>
                      {CATEGORY_LABELS[c]}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="ticket-priority">Priority</Label>
              <Select value={form.priority} onValueChange={(v) => setForm({ ...form, priority: v })}>
                <SelectTrigger id="ticket-priority" className="w-full">
                  <SelectValue placeholder="Pick a priority" />
                </SelectTrigger>
                <SelectContent>
                  {["LOW", "NORMAL", "HIGH"].map((p) => (
                    <SelectItem key={p} value={p}>
                      {statusLabel(p)}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="ticket-body">Details <span aria-hidden="true" className="text-destructive">*</span></Label>
            <Textarea
              id="ticket-body"
              required
              aria-required="true"
              rows={5}
              maxLength={2000}
              value={form.body}
              onChange={(e) => setForm({ ...form, body: e.target.value })}
              placeholder="Describe the issue and anything you have already tried (5-2000 characters)."
            />
          </div>
          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
              Cancel
            </Button>
            <MutButton type="submit" loading={loading} disabled={!valid}>
              Submit ticket
            </MutButton>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
