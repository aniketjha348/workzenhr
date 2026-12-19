"use client";

// Loans - new loan / advance dialog. Split from LoansTab.tsx
// (behavior-preserving): employee picker and loan terms fields.
import { useState } from "react";
import type { Dispatch, SetStateAction } from "react";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { FormDialog } from "@/components/shared/FormDialog";
import { Field } from "@/components/shared/Field";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { KIND_OPTIONS, emptyForm } from "./LoanShared";
import type { LoanForm } from "./LoanShared";

export function LoanCreateDialog({
  open,
  onOpenChange,
  onSubmit,
  submitting,
  employeeSearchInput,
  setEmployeeSearchInput,
  employees,
  employeesIsError,
  employeesError,
  handleRetryEmployees,
  form,
  setForm,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onSubmit: () => Promise<void>;
  submitting: boolean;
  employeeSearchInput: string;
  setEmployeeSearchInput: Dispatch<SetStateAction<string>>;
  employees: { rows: EmployeeOptionDTO[] } | undefined;
  employeesIsError: boolean;
  employeesError: Error | null;
  handleRetryEmployees: () => void;
  form: LoanForm;
  setForm: Dispatch<SetStateAction<LoanForm>>;
}) {
  const [emptyBaseline] = useState(() => JSON.stringify(emptyForm()));
  const dirty = JSON.stringify(form) !== emptyBaseline;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      onSubmit={onSubmit}
      submitting={submitting}
      dirty={dirty}
      title="New loan / advance"
      description="The EMI schedule is generated immediately; recovery starts once approved and the loan is active."
      submitLabel="Create loan"
      maxWidth="lg"
    >
      <Input
        placeholder="Search employees…"
        aria-label="Search employees"
        value={employeeSearchInput}
        onChange={(e) => setEmployeeSearchInput(e.target.value)}
      />
      {employeesIsError && (
        <InlineErrorMessage message={employeesError?.message ?? "Couldn't load employees."} error={employeesError} onRetry={handleRetryEmployees} />
      )}
      <Field labelMode="labelledBy" label="Employee" labelId="loan-employee" required>
        {({ labelId }) => (
          <Select value={form.employeeId} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
            <SelectTrigger aria-labelledby={labelId}>
              <SelectValue placeholder="Select employee" />
            </SelectTrigger>
            <SelectContent>
              {(employees?.rows ?? []).map((e) => (
                <SelectItem key={e.id} value={e.id}>
                  {e.name} ({e.employeeCode})
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}
      </Field>

      <div className="grid gap-4 sm:grid-cols-2">
        <Field labelMode="labelledBy" label="Type" labelId="loan-kind">
          {({ labelId }) => (
            <Select value={form.kind} onValueChange={(v) => setForm((f) => ({ ...f, kind: v as LoanForm["kind"] }))}>
              <SelectTrigger aria-labelledby={labelId}>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {KIND_OPTIONS.map((k) => (
                  <SelectItem key={k} value={k}>
                    {k}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Principal (₹)" controlId="loan-principal" required>
          <Input
            id="loan-principal"
            type="number"
            min={1}
            value={form.principal}
            onChange={(e) => setForm((f) => ({ ...f, principal: e.target.value }))}
          />
        </Field>
        <Field label="Annual interest (%)" controlId="loan-rate" hint="0 for an interest-free advance.">
          <Input
            id="loan-rate"
            type="number"
            min={0}
            max={50}
            step="0.01"
            value={form.interestRate}
            onChange={(e) => setForm((f) => ({ ...f, interestRate: e.target.value }))}
          />
        </Field>
        <Field label="Tenure (months)" controlId="loan-tenure" required>
          <Input
            id="loan-tenure"
            type="number"
            min={1}
            max={120}
            value={form.tenureMonths}
            onChange={(e) => setForm((f) => ({ ...f, tenureMonths: e.target.value }))}
          />
        </Field>
        <Field
          label="Fixed EMI (₹)"
          controlId="loan-emi"
          hint="Optional. Leave empty for the reducing-balance EMI."
        >
          <Input
            id="loan-emi"
            type="number"
            min={1}
            value={form.emiAmount}
            onChange={(e) => setForm((f) => ({ ...f, emiAmount: e.target.value }))}
          />
        </Field>
        <Field label="First EMI month" controlId="loan-start" required>
          <Input
            id="loan-start"
            type="date"
            value={form.startDate}
            onChange={(e) => setForm((f) => ({ ...f, startDate: e.target.value }))}
          />
        </Field>
      </div>

      <Field label="Reason / note" controlId="loan-reason">
        <Textarea
          id="loan-reason"
          rows={2}
          maxLength={300}
          value={form.reason}
          onChange={(e) => setForm((f) => ({ ...f, reason: e.target.value }))}
        />
      </Field>
    </FormDialog>
  );
}
