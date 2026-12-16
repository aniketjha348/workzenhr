"use client";

// Employee detail — salary revision dialog.
// Split from EmployeeDetailPage.tsx (behavior-preserving).
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { MutButton } from "@/components/shared/MutButton";
import { api } from "@/shared/middleware/client-api.client";
import { todayStr } from "@/shared/utils/format";
import type { SalaryStructureDTO } from "@/modules/payroll/types";

export function SalaryRevisionDialog({
  open, onOpenChange, employeeId, current,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  employeeId: string;
  current: SalaryStructureDTO | null;
}) {
  const qc = useQueryClient();
  const [basic, setBasic] = useState("");
  const [hra, setHra] = useState("");
  const [allowances, setAllowances] = useState("");
  const [variable, setVariable] = useState("0");
  const [effectiveFrom, setEffectiveFrom] = useState(todayStr());
  const [note, setNote] = useState("");
  const [syncKey, setSyncKey] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const fail = (key: string, message: string, controlId: string) => {
    setErrors((prev) => ({ ...prev, [key]: message }));
    document.getElementById(controlId)?.focus();
  };
  const clearError = (key: string) =>
    setErrors((prev) => {
      if (!prev[key]) return prev;
      const next = { ...prev };
      delete next[key];
      return next;
    });

  const nextKey = `${open}-${current?.id ?? "none"}`;
  if (nextKey !== syncKey) {
    // Render-phase reset when the dialog opens / target changes
    setSyncKey(nextKey);
    if (open) {
      setBasic(current ? String(current.basicMonthly) : "");
      setHra(current ? String(current.hraMonthly) : "");
      setAllowances(current ? String(current.otherAllowancesMonthly) : "");
      setVariable(current ? String(current.variablePayMonthly) : "0");
      setEffectiveFrom(todayStr());
      setNote("");
      setErrors({});
    }
  }

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/payroll/structures", {
        employeeId,
        basicMonthly: Number(basic),
        hraMonthly: Number(hra),
        otherAllowancesMonthly: Number(allowances),
        variablePayMonthly: Number(variable || 0),
        effectiveFrom,
        note: note.trim() || undefined,
      }),
    onSuccess: () => {
      toast.success("Salary revision saved");
      void qc.invalidateQueries({ queryKey: ["tenant", "employee", employeeId] });
      void qc.invalidateQueries({ queryKey: ["tenant", "employees"] });
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!mutation.isPending) onOpenChange(o); }}>
      <DialogContent className="rounded-lg">
        <DialogHeader>
          <DialogTitle>New salary revision</DialogTitle>
          <DialogDescription>
            Creates a new structure record and updates the employee&apos;s monthly salary. History is never overwritten.
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Basic (monthly)" required error={errors.basic} controlId="comp-basic">
            <Input id="comp-basic" type="number" min={0} value={basic} onChange={(e) => { setBasic(e.target.value); clearError("basic"); }} />
          </Field>
          <Field label="HRA (monthly)" required error={errors.hra} controlId="comp-hra">
            <Input id="comp-hra" type="number" min={0} value={hra} onChange={(e) => { setHra(e.target.value); clearError("hra"); }} />
          </Field>
          <Field label="Other allowances (monthly)" controlId="comp-allowances">
            <Input id="comp-allowances" type="number" min={0} value={allowances} onChange={(e) => setAllowances(e.target.value)} />
          </Field>
          <Field label="Variable pay (monthly)" controlId="comp-variable">
            <Input id="comp-variable" type="number" min={0} value={variable} onChange={(e) => setVariable(e.target.value)} />
          </Field>
          <Field label="Effective from" required error={errors.effectiveFrom} controlId="comp-effective-from">
            <Input id="comp-effective-from" type="date" value={effectiveFrom} onChange={(e) => { setEffectiveFrom(e.target.value); clearError("effectiveFrom"); }} />
          </Field>
          <Field label="Note" className="sm:col-span-2" controlId="comp-note">
            <Textarea id="comp-note" className="min-h-16" value={note} onChange={(e) => setNote(e.target.value)} placeholder="e.g. Annual increment — cycle 2027" />
          </Field>
        </div>
        <DialogFooter>
          <MutButton variant="outline" onClick={() => onOpenChange(false)}>Cancel</MutButton>
          <MutButton
            loading={mutation.isPending}
            onClick={() => {
              if (!basic) {
                fail("basic", "Basic is required.", "comp-basic");
                return;
              }
              if (!hra) {
                fail("hra", "HRA is required.", "comp-hra");
                return;
              }
              if (!effectiveFrom) {
                fail("effectiveFrom", "Effective date is required.", "comp-effective-from");
                return;
              }
              mutation.mutate();
            }}
          >
            Save revision
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
