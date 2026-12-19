"use client";

// New expense claim wizard (issue #115).
//
// Three steps -- details, receipt, review -- with the category policy checked
// inline: limits warn while filing (never reject later at approval) and a
// mandatory receipt blocks submission, not draft saving. The receipt file is
// uploaded after the draft is created (ExpensesPage orchestrates create ->
// upload -> submit) because the receipt endpoint is claim-scoped.
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, Check, FileWarning, IndianRupee, Paperclip, ShieldCheck } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { todayStr } from "@/shared/utils/format";
import type { ExpensePolicyCheckDTO } from "@/modules/expenses/types";
import { evaluateExpensePolicy } from "@/modules/expenses/services/expense-policy";
import { validateReceiptFile } from "@/modules/expenses/services/receipt";
import { FormDialog } from "@/components/shared/FormDialog";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { CATEGORY_LABELS, EXPENSE_CATEGORIES, EXPENSE_POLICIES_URL } from "./expenses-constants";
import { LocalReceiptPreview } from "./ReceiptPreview";

export interface ClaimForm {
  title: string;
  category: string;
  expenseDate: string;
  amount: string;
  description: string;
  receiptName: string;
  receiptFile: File | null;
  submit: boolean;
}

const EMPTY_CLAIM_FORM: ClaimForm = {
  title: "",
  category: "LOCAL_TRAVEL",
  expenseDate: "",
  amount: "",
  description: "",
  receiptName: "",
  receiptFile: null,
  submit: true,
};

const STEPS = ["Details", "Receipt", "Review"] as const;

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
  const [step, setStep] = useState(0);

  // Server rule: the expense date must fall within [today - 90d, today].
  // `earliest` is derived deterministically from `today` (no Date.now() during
  // render -- react-hooks/purity).
  const today = todayStr();
  const [todayYear, todayMonth, todayDay] = today.split("-").map(Number);
  const earliest = localDateStr(new Date(todayYear, todayMonth - 1, todayDay - 90));

  // Re-seed whenever the dialog opens -- guarded render-phase reset (React
  // docs pattern, mirrors the assets form), not an effect.
  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm({ ...EMPTY_CLAIM_FORM, expenseDate: today });
      setStep(0);
    }
  }

  const amountNum = Number(form.amount);
  const amountValid =
    Number.isFinite(amountNum) &&
    amountNum > 0 &&
    amountNum <= 1000000 &&
    Math.abs(amountNum * 100 - Math.round(amountNum * 100)) < 1e-6;
  const detailsValid =
    form.title.trim().length >= 3 &&
    form.title.trim().length <= 120 &&
    form.expenseDate >= earliest &&
    form.expenseDate <= today &&
    amountValid;

  // Entry-time policy check: limits and committed spend for this category.
  const check = useQuery({
    queryKey: ["expenses", "policy-check", form.category, form.amount],
    queryFn: () =>
      api.get<ExpensePolicyCheckDTO>(
        `${EXPENSE_POLICIES_URL}/check?category=${encodeURIComponent(form.category)}&amount=${encodeURIComponent(form.amount)}`
      ),
    enabled: open && amountValid,
    retry: false,
  });
  const warnings = evaluateExpensePolicy(check.data);
  const receiptRequired = Boolean(check.data?.receiptRequired);
  const fileError = validateReceiptFile(form.receiptFile);
  const receiptMissing = receiptRequired && !form.receiptFile;
  // A mandatory receipt only blocks submission -- drafts stay savable so the
  // receipt can be attached later from the claim detail.
  const receiptStepValid = !fileError;
  const finalValid = detailsValid && !fileError && !(form.submit && receiptMissing);

  function submit() {
    if (!finalValid || loading) return;
    onSave(form);
  }

  const stepValid = step === 0 ? detailsValid : step === 1 ? receiptStepValid : finalValid;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={loading}
      onSubmit={step === 2 ? submit : () => stepValid && setStep(step + 1)}
      title="New expense claim"
      description="Expenses must be dated within the last 90 days. Limits warn you while filing; they never reject the claim later."
      maxWidth="lg"
      footer={
        <FormDialog.Footer>
          <FormDialog.Cancel />
          {step > 0 && (
            <Button type="button" variant="ghost" disabled={loading} onClick={() => setStep(step - 1)}>
              Back
            </Button>
          )}
          {step < 2 ? (
            <Button type="button" disabled={!stepValid} onClick={() => setStep(step + 1)}>
              Next
            </Button>
          ) : (
            <FormDialog.Submit disabled={!finalValid}>{form.submit ? "Submit claim" : "Save draft"}</FormDialog.Submit>
          )}
        </FormDialog.Footer>
      }
    >
      <ol className="flex items-center gap-2 text-xs" aria-label="Claim wizard steps">
        {STEPS.map((label, index) => (
          <li key={label} className="flex items-center gap-2" aria-current={index === step ? "step" : undefined}>
            <span
              className={
                index < step
                  ? "flex h-5 w-5 items-center justify-center rounded-full bg-success text-success-foreground"
                  : index === step
                    ? "flex h-5 w-5 items-center justify-center rounded-full bg-primary text-primary-foreground"
                    : "flex h-5 w-5 items-center justify-center rounded-full border text-muted-foreground"
              }
            >
              {index < step ? <Check className="h-3 w-3" aria-hidden="true" /> : index + 1}
            </span>
            <span className={index === step ? "font-medium" : "text-muted-foreground"}>{label}</span>
            {index < STEPS.length - 1 && <span aria-hidden="true" className="h-px w-4 bg-border" />}
          </li>
        ))}
      </ol>

      {step === 0 && (
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="claim-title">Title</Label>
            <Input
              id="claim-title"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="e.g. Client visit -- taxi and lunch"
              aria-describedby="claim-title-hint"
            />
            <p id="claim-title-hint" className="text-xs text-muted-foreground">3-120 characters</p>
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
          <div className="space-y-1.5">
            <Label htmlFor="claim-amount">Amount</Label>
            <div className="relative">
              <span className="pointer-events-none absolute inset-y-0 left-3 flex items-center text-sm text-muted-foreground">
                <IndianRupee className="h-3.5 w-3.5" aria-hidden="true" />
              </span>
              <Input
                id="claim-amount"
                type="number"
                min={0.01}
                step="0.01"
                className="pl-8 tabular-nums"
                value={form.amount}
                onChange={(e) => setForm({ ...form, amount: e.target.value })}
                placeholder="0"
                aria-describedby="claim-amount-hint"
              />
            </div>
            <p id="claim-amount-hint" className="text-xs text-muted-foreground">
              Maximum ₹10,00,000 with up to 2 decimal places
            </p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="claim-description">Description</Label>
            <Textarea
              id="claim-description"
              rows={3}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              placeholder="Optional -- what was this expense for?"
            />
          </div>
        </div>
      )}

      {step === 1 && (
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="claim-receipt-file">Receipt file</Label>
            <Input
              id="claim-receipt-file"
              type="file"
              accept=".pdf,.png,.jpg,.jpeg,.webp"
              onChange={(e) => setForm({ ...form, receiptFile: e.target.files?.[0] ?? null })}
              aria-describedby="claim-receipt-hint"
            />
            <p id="claim-receipt-hint" className="text-xs text-muted-foreground">
              PDF, PNG, JPEG or WebP up to 5 MB. Uploaded when the claim is saved.
            </p>
            {fileError && (
              <p role="alert" className="flex items-center gap-1.5 text-xs text-danger">
                <FileWarning className="h-3.5 w-3.5" aria-hidden="true" /> {fileError}
              </p>
            )}
          </div>

          <LocalReceiptPreview file={form.receiptFile} />

          <div className="space-y-1.5">
            <Label htmlFor="claim-receipt-name">Receipt reference (optional)</Label>
            <Input
              id="claim-receipt-name"
              value={form.receiptName}
              onChange={(e) => setForm({ ...form, receiptName: e.target.value })}
              placeholder="e.g. invoice-feb.pdf"
            />
          </div>

          <PolicyCheckBlock
            loading={check.isLoading}
            error={check.isError ? check.error : null}
            onRetry={() => void check.refetch()}
            warnings={warnings}
            receiptRequired={receiptRequired}
            receiptMissing={receiptMissing}
          />
        </div>
      )}

      {step === 2 && (
        <div className="space-y-4">
          <div className="divide-y rounded-lg border text-sm">
            <SummaryRow label="Title" value={form.title} />
            <SummaryRow label="Category" value={CATEGORY_LABELS[form.category] ?? form.category} />
            <SummaryRow label="Expense date" value={form.expenseDate} />
            <SummaryRow label="Amount" value={`₹${Number(form.amount).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`} />
            {form.description.trim() && <SummaryRow label="Description" value={form.description} />}
            <SummaryRow
              label="Receipt"
              value={
                form.receiptFile
                  ? form.receiptFile.name
                  : form.receiptName.trim() || (receiptRequired ? "Required -- missing" : "None")
              }
            />
          </div>

          <PolicyCheckBlock
            loading={check.isLoading}
            error={check.isError ? check.error : null}
            onRetry={() => void check.refetch()}
            warnings={warnings}
            receiptRequired={receiptRequired}
            receiptMissing={receiptMissing}
          />

          <div className="flex items-center justify-between gap-4 rounded-lg border px-3 py-2.5">
            <div className="space-y-0.5">
              <Label htmlFor="claim-submit">Submit for approval now</Label>
              <p className="text-xs text-muted-foreground">
                Turn off to keep the claim as a private draft (a mandatory receipt is only enforced on submit).
              </p>
            </div>
            <Switch id="claim-submit" checked={form.submit} onCheckedChange={(v) => setForm({ ...form, submit: v })} />
          </div>
        </div>
      )}
    </FormDialog>
  );
}

function PolicyCheckBlock({
  loading,
  error,
  onRetry,
  warnings,
  receiptRequired,
  receiptMissing,
}: {
  loading: boolean;
  error: Error | null;
  onRetry: () => void;
  warnings: { kind: string; message: string }[];
  receiptRequired: boolean;
  receiptMissing: boolean;
}) {
  if (error) {
    return <InlineErrorMessage message={error.message} error={error} onRetry={onRetry} />;
  }
  if (loading) {
    return <p className="text-xs text-muted-foreground">Checking the reimbursement policy…</p>;
  }
  if (!warnings.length && !receiptRequired) {
    return (
      <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
        <ShieldCheck className="h-3.5 w-3.5" aria-hidden="true" /> Within the policy limits for this category.
      </p>
    );
  }
  return (
    <div className="space-y-2">
      {warnings.length > 0 && (
        <div role="status" className="rounded-lg border border-warning/40 bg-warning-subtle px-3 py-2 text-sm">
          {warnings.map((warning) => (
            <p key={warning.kind} className="flex items-start gap-2 text-warning-foreground dark:text-warning">
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <span>
                {warning.message} You can still submit -- this is a warning, not a rejection.
              </span>
            </p>
          ))}
        </div>
      )}
      {receiptRequired && (
        <p className={receiptMissing ? "flex items-center gap-1.5 text-xs text-danger" : "flex items-center gap-1.5 text-xs text-muted-foreground"}>
          <Paperclip className="h-3.5 w-3.5" aria-hidden="true" />
          {receiptMissing
            ? "A receipt is mandatory for this category -- attach one before submitting."
            : "Receipt attached (mandatory for this category)."}
        </p>
      )}
    </div>
  );
}

function SummaryRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-start justify-between gap-4 px-3 py-2">
      <span className="text-muted-foreground">{label}</span>
      <span className="text-right font-medium">{value}</span>
    </div>
  );
}
