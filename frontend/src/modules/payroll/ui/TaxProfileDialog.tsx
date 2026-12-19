"use client";

// Payroll - tax profile edit dialog. Split from EmployeeTaxProfiles.tsx
// (behavior-preserving).
import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { DECLARATION_FIELDS } from "./TaxProfileShared";
import type { TaxRow } from "./TaxProfileShared";

export function TaxProfileDialog({
  row, financialYear, onClose, onSaved,
}: {
  row: TaxRow;
  financialYear: string;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [regime, setRegime] = useState(row.regime);
  const [rent, setRent] = useState(String(row.rentPaidAnnual || ""));
  const [metro, setMetro] = useState(row.metroCity);
  const [priorIncome, setPriorIncome] = useState(String(row.priorEmployerIncome || ""));
  const [priorTds, setPriorTds] = useState(String(row.priorEmployerTds || ""));
  const [otherIncome, setOtherIncome] = useState(String(row.otherIncome || ""));
  const [hpLoss, setHpLoss] = useState(String(row.housePropertyLoss || ""));
  const initialDecl = Object.fromEntries(DECLARATION_FIELDS.map((f) => [f.key, String(row.declarations[f.key] ?? "")]));
  const [decl, setDecl] = useState<Record<string, string>>(initialDecl);
  // Dirty baseline for the discard guard: the row values as seeded on mount
  // (this dialog always mounts fresh for one row).
  const [baseline] = useState(() => JSON.stringify({
    regime: row.regime,
    rent: String(row.rentPaidAnnual || ""),
    metro: row.metroCity,
    priorIncome: String(row.priorEmployerIncome || ""),
    priorTds: String(row.priorEmployerTds || ""),
    otherIncome: String(row.otherIncome || ""),
    hpLoss: String(row.housePropertyLoss || ""),
    decl: initialDecl,
  }));
  const dirty =
    JSON.stringify({ regime, rent, metro, priorIncome, priorTds, otherIncome, hpLoss, decl }) !== baseline;

  const mutation = useMutation({
    mutationFn: () =>
      api.put(`/api/v1/tenant/payroll/tax-profiles`, {
        employeeId: row.employeeId,
        financialYear,
        regime,
        rentPaidAnnual: Number(rent) || 0,
        metroCity: metro,
        priorEmployerIncome: Number(priorIncome) || 0,
        priorEmployerTds: Number(priorTds) || 0,
        otherIncome: Number(otherIncome) || 0,
        housePropertyLoss: Number(hpLoss) || 0,
        declarations: {
          ...row.declarations,
          ...Object.fromEntries(DECLARATION_FIELDS.map((f) => [f.key, Number(decl[f.key]) || 0])),
        },
      }),
    onSuccess: () => {
      toast.success("Tax profile saved");
      onSaved();
      onClose();
    },
    onError: (e: Error) => toast.error(e.message),
  });

  return (
    <FormDialog
      open
      onOpenChange={(o) => { if (!o) onClose(); }}
      title={`Tax profile · ${row.employeeName}`}
      description={`${financialYear} · ${row.employeeCode}`}
      maxWidth="xl"
      className="max-h-[90vh] overflow-y-auto"
      dirty={dirty}
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => mutation.mutate()}
    >

        <div className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="tp-regime">Tax regime</Label>
              <Select value={regime} onValueChange={(v) => setRegime(v as "NEW" | "OLD")}>
                <SelectTrigger id="tp-regime"><SelectValue /></SelectTrigger>
                <SelectContent>
                  <SelectItem value="NEW">New regime</SelectItem>
                  <SelectItem value="OLD">Old regime</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="tp-rent">Rent paid (annual)</Label>
              <Input id="tp-rent" type="number" min={0} value={rent} onChange={(e) => setRent(e.target.value)} />
            </div>
            <div className="flex items-center gap-2 pt-1">
              <Switch id="tp-metro" checked={metro} onCheckedChange={setMetro} />
              <Label htmlFor="tp-metro">Metro city (HRA 50%)</Label>
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="tp-prior-income">Prior employer income</Label>
              <Input id="tp-prior-income" type="number" min={0} value={priorIncome} onChange={(e) => setPriorIncome(e.target.value)} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="tp-prior-tds">Prior employer TDS</Label>
              <Input id="tp-prior-tds" type="number" min={0} value={priorTds} onChange={(e) => setPriorTds(e.target.value)} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="tp-other">Other income</Label>
              <Input id="tp-other" type="number" min={0} value={otherIncome} onChange={(e) => setOtherIncome(e.target.value)} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="tp-hp">House property loss</Label>
              <Input id="tp-hp" type="number" min={0} value={hpLoss} onChange={(e) => setHpLoss(e.target.value)} />
            </div>
          </div>

          <div className="space-y-2 border-t pt-3">
            <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Declarations (₹)</p>
            <div className="grid gap-3 sm:grid-cols-2">
              {DECLARATION_FIELDS.map((f) => (
                <div key={f.key} className="space-y-1.5">
                  <Label htmlFor={`tp-decl-${f.key}`}>{f.label}</Label>
                  <Input
                    id={`tp-decl-${f.key}`}
                    type="number"
                    min={0}
                    value={decl[f.key] ?? ""}
                    onChange={(e) => setDecl((d) => ({ ...d, [f.key]: e.target.value }))}
                  />
                </div>
              ))}
            </div>
          </div>
        </div>

        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit>Save profile</FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
