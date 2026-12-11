"use client";

// New expense claim dialog. Split from ExpensesPage.tsx
// (behavior-preserving).
import { useState } from "react";
import { todayStr } from "@/shared/utils/format";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { CATEGORY_LABELS, EXPENSE_CATEGORIES } from "./expenses-constants";

export interface ClaimForm {
  title: string;
  category: string;
  expenseDate: string;
  amount: string;
  description: string;
  receiptName: string;
  submit: boolean;
}

const EMPTY_CLAIM_FORM: ClaimForm = {
  title: "",
  category: "LOCAL_TRAVEL",
  expenseDate: "",
  amount: "",
  description: "",
  receiptName: "",
  submit: true,
};

function localDateStr(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

export function NewClaimDialog({
  open,
  onOpenChange,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSave: (form: ClaimForm) => void;
}) {
  const [form, setForm] = useState<ClaimForm>(EMPTY_CLAIM_FORM);

  // Server rule: the expense date must fall within [today - 90d, today].
  // `earliest` is derived deterministically from `today` (no Date.now()
  // during render — react-hooks/purity).
  const today = todayStr();
  const [todayYear, todayMonth, todayDay] = today.split("-").map(Number);
  const earliest = localDateStr(new Date(todayYear, todayMonth - 1, todayDay - 90));

  // Re-seed whenever the dialog opens — guarded render-phase reset (React
  // docs pattern, mirrors the assets form), not an effect.
  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm({ ...EMPTY_CLAIM_FORM, expenseDate: today });
  }

  const amountNum = Number(form.amount);
  const valid =
    form.title.trim().length >= 3 &&
    form.title.trim().length <= 120 &&
    form.expenseDate >= earliest &&
    form.expenseDate <= today &&
    Number.isFinite(amountNum) &&
    amountNum > 0 &&
    amountNum <= 1000000 &&
    Math.abs(amountNum * 100 - Math.round(amountNum * 100)) < 1e-6;

  function submit() {
    if (!valid || loading) return;
    onSave(form);
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={loading}
      onSubmit={submit}
      title="New expense claim"
      description="Expenses must be dated within the last 90 days."
      maxWidth="lg"
      footer={
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>{form.submit ? "Submit claim" : "Save draft"}</FormDialog.Submit>
        </FormDialog.Footer>
      }
    >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="claim-title">Title</Label>
            <Input
              id="claim-title"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="e.g. Client visit — taxi and lunch"
              aria-describedby="claim-title-hint"
            />
            <p id="claim-title-hint" className="text-xs text-muted-foreground">3–120 characters</p>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="claim-category">Category</Label>
              <Select value={form.category} onValueChange={(v) => setForm({ ...form, category: v })}>
                <SelectTrigger id="claim-category" className="w-full">
                  <SelectValue placeholder="Pick a category" />
                </SelectTrigger>
                <SelectContent>
                  {EXPENSE_CATEGORIES.map((c) => (
                    <SelectItem key={c} value={c}>
                      {CATEGORY_LABELS[c]}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="claim-date">Expense date</Label>
              <Input
                id="claim-date"
                type="date"
                min={earliest}
                max={today}
                value={form.expenseDate}
                onChange={(e) => setForm({ ...form, expenseDate: e.target.value })}
                aria-describedby="claim-date-hint"
              />
              <p id="claim-date-hint" className="text-xs text-muted-foreground">Must be within the last 90 days</p>
            </div>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="claim-amount">Amount</Label>
              <div className="relative">
                <span className="pointer-events-none absolute inset-y-0 left-3 flex items-center text-sm text-muted-foreground">₹</span>
                <Input
                  id="claim-amount"
                  type="number"
                  min={0.01}
                  step="0.01"
                  className="pl-7 tabular-nums"
                  value={form.amount}
                  onChange={(e) => setForm({ ...form, amount: e.target.value })}
                  placeholder="0"
                  aria-describedby="claim-amount-hint"
                />
              </div>
              <p id="claim-amount-hint" className="text-xs text-muted-foreground">Maximum ₹10,00,000 with up to 2 decimal places</p>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="claim-receipt">Receipt (optional)</Label>
              <Input
                id="claim-receipt"
                value={form.receiptName}
                onChange={(e) => setForm({ ...form, receiptName: e.target.value })}
                placeholder="e.g. invoice-feb.pdf"
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="claim-description">Description</Label>
            <Textarea
              id="claim-description"
              rows={3}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              placeholder="Optional — what was this expense for?"
            />
          </div>
          <div className="flex items-center justify-between gap-4 rounded-lg border px-3 py-2.5">
            <div className="space-y-0.5">
              <Label htmlFor="claim-submit">Submit for approval now</Label>
              <p className="text-xs text-muted-foreground">Turn off to keep the claim as a private draft.</p>
            </div>
            <Switch id="claim-submit" checked={form.submit} onCheckedChange={(v) => setForm({ ...form, submit: v })} />
          </div>
        </div>
    </FormDialog>
  );
}
