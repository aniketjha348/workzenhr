"use client";

// Payroll rules - publish a new rule version dialog. Split from
// PayrollRules.tsx (behavior-preserving).
import { useState } from "react";
import type { PayrollRuleConfig, PayrollRuleDTO } from "@/modules/payroll/types";
import { DEFAULT_PAYROLL_RULE_CONFIG } from "@/modules/payroll/calculators/payroll-engine";
import { MutButton } from "@/components/shared/MutButton";
import { PtPresetPicker } from "./PtPresetPicker";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { NumField, Section, SlabEditor, type SlabValue } from "./PayrollRuleDialogBits";

export function RuleVersionDialog({
  open,
  onOpenChange,
  latest,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  latest: PayrollRuleDTO | null;
  loading: boolean;
  onSave: (name: string, config: PayrollRuleConfig) => void;
}) {
  const [name, setName] = useState("");
  const [pfEnabled, setPfEnabled] = useState(true);
  const [pfEmployee, setPfEmployee] = useState("12");
  const [pfEmployer, setPfEmployer] = useState("12");
  const [pfCeiling, setPfCeiling] = useState("15000");
  const [esiEnabled, setEsiEnabled] = useState(true);
  const [esiEmployee, setEsiEmployee] = useState("0.75");
  const [esiEmployer, setEsiEmployer] = useState("3.25");
  const [esiThreshold, setEsiThreshold] = useState("21000");
  const [ptEnabled, setPtEnabled] = useState(true);
  const [ptSlabs, setPtSlabs] = useState<SlabValue[]>([{ upTo: "", value: "" }]);
  const [ptFebruaryAmount, setPtFebruaryAmount] = useState("");
  const [ptAnnualCap, setPtAnnualCap] = useState("");
  const [tdsEnabled, setTdsEnabled] = useState(true);
  const [tdsStandard, setTdsStandard] = useState("75000");
  const [tdsCess, setTdsCess] = useState("4");
  const [tdsSlabs, setTdsSlabs] = useState<SlabValue[]>([{ upTo: "", value: "" }]);

  // Seed from the active version (rates as %, money absolute) — guarded
  // render-phase re-seed, fires whenever the dialog reopens.
  const seedKey = open ? (latest?.id ?? "blank") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null && latest) {
      setName(`${latest.name} (update)`);
      setPfEnabled(latest.config.pf.enabled);
      setPfEmployee(String(latest.config.pf.employeeRate * 100));
      setPfEmployer(String(latest.config.pf.employerRate * 100));
      setPfCeiling(String(latest.config.pf.wageCeilingMonthly));
      setEsiEnabled(latest.config.esi.enabled);
      setEsiEmployee(String(latest.config.esi.employeeRate * 100));
      setEsiEmployer(String(latest.config.esi.employerRate * 100));
      setEsiThreshold(String(latest.config.esi.grossThresholdMonthly));
      setPtEnabled(latest.config.professionalTax.enabled);
      setPtSlabs(latest.config.professionalTax.slabs.map((s) => ({ upTo: String(s.upToGrossMonthly), value: String(s.amount) })));
      setPtFebruaryAmount(
        latest.config.professionalTax.februaryAmount != null ? String(latest.config.professionalTax.februaryAmount) : ""
      );
      setPtAnnualCap(latest.config.professionalTax.annualCap != null ? String(latest.config.professionalTax.annualCap) : "");
      setTdsEnabled(latest.config.tds.enabled);
      setTdsStandard(String(latest.config.tds.standardDeductionAnnual));
      setTdsCess(String(latest.config.tds.cessRate * 100));
      setTdsSlabs(latest.config.tds.slabs.map((s) => ({ upTo: String(s.upToAnnualIncome), value: String(s.rate * 100) })));
    }
  }

  const num = (v: string) => Number(v) || 0;
  const pct = (v: string) => (num(v) || 0) / 100;

  const valid =
    name.trim().length >= 3 &&
    ptSlabs.length > 0 &&
    tdsSlabs.length > 0 &&
    ptSlabs.every((s) => num(s.upTo) >= 0 && num(s.value) >= 0) &&
    tdsSlabs.every((s) => num(s.upTo) >= 0 && num(s.value) >= 0);

  const build = (): PayrollRuleConfig => ({
    pf: { enabled: pfEnabled, employeeRate: pct(pfEmployee), employerRate: pct(pfEmployer), wageCeilingMonthly: num(pfCeiling) },
    esi: { enabled: esiEnabled, employeeRate: pct(esiEmployee), employerRate: pct(esiEmployer), grossThresholdMonthly: num(esiThreshold) },
    professionalTax: {
      enabled: ptEnabled,
      slabs: ptSlabs.map((s) => ({ upToGrossMonthly: num(s.upTo), amount: num(s.value) })),
      // Optional state extras (Maharashtra-style February amount, annual cap).
      ...(num(ptFebruaryAmount) > 0 ? { februaryAmount: num(ptFebruaryAmount) } : {}),
      ...(num(ptAnnualCap) > 0 ? { annualCap: num(ptAnnualCap) } : {}),
    },
    tds: {
      // Carry forward fields this dialog does not edit (old-regime schedule,
      // surcharge bands, 87A rebate) instead of silently resetting them.
      ...(latest?.config.tds ?? {}),
      enabled: tdsEnabled,
      standardDeductionAnnual: num(tdsStandard),
      cessRate: pct(tdsCess),
      slabs: tdsSlabs.map((s) => ({ upToAnnualIncome: num(s.upTo), rate: pct(s.value) })),
    },
    gratuity: latest?.config.gratuity ?? DEFAULT_PAYROLL_RULE_CONFIG.gratuity,
    statutoryBonus: latest?.config.statutoryBonus ?? DEFAULT_PAYROLL_RULE_CONFIG.statutoryBonus,
  });

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>Publish a new rule version</DialogTitle>
          <DialogDescription>
            Creates the next version as active and deactivates {latest ? `v${latest.version}` : "previous versions"}. Rates are percentages.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-5">
          <div className="space-y-1.5">
            <Label htmlFor="rule-name">Version name</Label>
            <Input id="rule-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. FY2028 statutory update" />
          </div>

          <Section title="Provident Fund (PF)" enabled={pfEnabled} onToggle={setPfEnabled}>
            <div className="grid grid-cols-3 gap-3">
              <NumField label="Employee %" value={pfEmployee} onChange={setPfEmployee} />
              <NumField label="Employer %" value={pfEmployer} onChange={setPfEmployer} />
              <NumField label="EPS wage ceiling" value={pfCeiling} onChange={setPfCeiling} />
            </div>
            <div className="mt-3 flex flex-wrap gap-2">
              <Button type="button" variant="outline" size="sm" onClick={() => setPfCeiling("15000")}>
                ₹15,000 statutory EPS ceiling
              </Button>
              <Button type="button" variant="outline" size="sm" onClick={() => setPfCeiling("25000")}>
                ₹25,000 higher wage base
              </Button>
            </div>
            <p className="mt-2 text-xs text-muted-foreground">
              Caps only EPS diversion; PF/EDLI are on full PF wages. ₹25,000 is a voluntary higher-wage base —
              confirm with CA/EPFO before publishing.
            </p>
          </Section>

          <Section title="ESI" enabled={esiEnabled} onToggle={setEsiEnabled}>
            <div className="grid grid-cols-3 gap-3">
              <NumField label="Employee %" value={esiEmployee} onChange={setEsiEmployee} />
              <NumField label="Employer %" value={esiEmployer} onChange={setEsiEmployer} />
              <NumField label="Gross threshold" value={esiThreshold} onChange={setEsiThreshold} />
            </div>
          </Section>

          <Section title="Professional tax" enabled={ptEnabled} onToggle={setPtEnabled}>
            <PtPresetPicker
              onApply={(rows, extra) => {
                setPtSlabs(rows);
                setPtFebruaryAmount(extra.februaryAmount != null ? String(extra.februaryAmount) : "");
                setPtAnnualCap(extra.annualCap != null ? String(extra.annualCap) : "");
              }}
            />
            <SlabEditor headers={["Monthly gross up to", "Amount"]} rows={ptSlabs} onChange={setPtSlabs} />
            <div className="grid gap-3 sm:grid-cols-2">
              <div className="grid gap-1.5">
                <Label htmlFor="pt-february-amount">February amount (optional)</Label>
                <Input
                  id="pt-february-amount"
                  type="number"
                  min={0}
                  value={ptFebruaryAmount}
                  onChange={(e) => setPtFebruaryAmount(e.target.value)}
                  placeholder="e.g. 300 for Maharashtra"
                />
              </div>
              <div className="grid gap-1.5">
                <Label htmlFor="pt-annual-cap">Annual cap (optional)</Label>
                <Input
                  id="pt-annual-cap"
                  type="number"
                  min={0}
                  value={ptAnnualCap}
                  onChange={(e) => setPtAnnualCap(e.target.value)}
                  placeholder="e.g. 2500"
                />
              </div>
            </div>
          </Section>

          <Section title="TDS" enabled={tdsEnabled} onToggle={setTdsEnabled}>
            <div className="mb-3 grid grid-cols-2 gap-3">
              <NumField label="Standard deduction (annual)" value={tdsStandard} onChange={setTdsStandard} />
              <NumField label="Cess %" value={tdsCess} onChange={setTdsCess} />
            </div>
            <SlabEditor headers={["Annual income up to", "Rate %"]} rows={tdsSlabs} onChange={setTdsSlabs} />
          </Section>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSave(name.trim(), build())}>
            Publish version
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
