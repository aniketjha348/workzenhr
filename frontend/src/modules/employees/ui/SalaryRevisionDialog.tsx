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
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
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
          <div>
            <Label htmlFor="comp-basic" className="text-xs text-muted-foreground">Basic (monthly) *</Label>
            <Input id="comp-basic" type="number" min={0} className="mt-1" value={basic} onChange={(e) => setBasic(e.target.value)} />
          </div>
          <div>
            <Label htmlFor="comp-hra" className="text-xs text-muted-foreground">HRA (monthly) *</Label>
            <Input id="comp-hra" type="number" min={0} className="mt-1" value={hra} onChange={(e) => setHra(e.target.value)} />
          </div>
          <div>
            <Label htmlFor="comp-allowances" className="text-xs text-muted-foreground">Other allowances (monthly)</Label>
            <Input id="comp-allowances" type="number" min={0} className="mt-1" value={allowances} onChange={(e) => setAllowances(e.target.value)} />
          </div>
          <div>
            <Label htmlFor="comp-variable" className="text-xs text-muted-foreground">Variable pay (monthly)</Label>
            <Input id="comp-variable" type="number" min={0} className="mt-1" value={variable} onChange={(e) => setVariable(e.target.value)} />
          </div>
          <div>
            <Label htmlFor="comp-effective-from" className="text-xs text-muted-foreground">Effective from *</Label>
            <Input id="comp-effective-from" type="date" className="mt-1" value={effectiveFrom} onChange={(e) => setEffectiveFrom(e.target.value)} />
          </div>
          <div className="sm:col-span-2">
            <Label htmlFor="comp-note" className="text-xs text-muted-foreground">Note</Label>
            <Textarea id="comp-note" className="mt-1 min-h-16" value={note} onChange={(e) => setNote(e.target.value)} placeholder="e.g. Annual increment — cycle 2027" />
          </div>
        </div>
        <DialogFooter>
          <MutButton variant="outline" onClick={() => onOpenChange(false)}>Cancel</MutButton>
          <MutButton
            loading={mutation.isPending}
            onClick={() => {
              if (!basic || !hra || !effectiveFrom) {
                toast.error("Basic, HRA and effective date are required.");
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
