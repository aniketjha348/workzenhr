"use client";

// Supporting computation preview + print (Form 16 Part B ≤FY2025-26; Part C
// Annexure-I computation for Form 130 years). NOT the statutory certificate —
// that is TRACES-issued and published via the TDS Certificates tab. Data comes
// from the Annexure II row (annual payslip aggregates + tax profile), the
// tenant statutory profile and the active payroll rule. 87A rebate, surcharge
// and senior-citizen exemptions come from the same configuration/helpers as
// the monthly engine, so the certificate cannot diverge from payslips.
import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { useQuery } from "@tanstack/react-query";
import { Printer } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { computeForm16 } from "@/modules/payroll/calculators/form16";
import { isSeniorCitizen, isVerySeniorCitizen } from "@/modules/payroll/calculators/chapter-vi-a";
import { certificateForFinancialYear } from "@/modules/payroll/calculators/tax-certificate";
import type { AnnexureTwoRow } from "@/modules/payroll/calculators/annexure-two";
import type { StatutoryProfileDTO } from "../types";
import { loadPayrollRules } from "./PayrollRules";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";

const inr = (n: number) => `₹${Math.round(n).toLocaleString("en-IN")}`;

export function Form16PartBDialog({
  row, financialYear, onClose,
}: {
  row: AnnexureTwoRow;
  financialYear: string;
  onClose: () => void;
}) {
  const settingsQ = useQuery({
    queryKey: ["tenant-settings"],
    queryFn: () => api.get<{ statutory: StatutoryProfileDTO | null }>("/api/v1/tenant/settings"),
  });
  const rulesQ = useQuery({
    queryKey: ["payroll", "rules"],
    queryFn: loadPayrollRules,
  });

  const [printing, setPrinting] = useState(false);
  useEffect(() => {
    if (!printing) return;
    document.body.classList.add("form16-printing");
    const after = () => {
      setPrinting(false);
      document.body.classList.remove("form16-printing");
    };
    window.addEventListener("afterprint", after);
    const timer = window.setTimeout(() => window.print(), 50);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener("afterprint", after);
      document.body.classList.remove("form16-printing");
    };
  }, [printing]);

  const tdsConfig = rulesQ.data?.current?.config.tds;
  // Age flags at FY end (31 Mar): 60+ unlocks 80D-senior/80TTB and the ₹3L
  // old-regime basic exemption; 80+ the ₹5L exemption.
  const fyEndYear = Number(financialYear.slice(0, 4)) + 1;
  const fyEnd = `${fyEndYear}-03-31`;
  const computation = tdsConfig
    ? computeForm16({
        financialYear,
        isSeniorSelf: isSeniorCitizen(row.dateOfBirth, fyEnd),
        isVerySeniorSelf: isVerySeniorCitizen(row.dateOfBirth, fyEnd),
        employee: { name: row.employeeName, code: row.employeeCode, pan: row.pan },
        annual: {
          gross: row.grossSalary,
          basic: row.basic,
          hra: row.hra,
          allowances: row.allowances,
          pfEmployee: row.pfEmployee,
          professionalTax: row.professionalTax,
          tds: row.tdsDeducted,
        },
        profile: {
          regime: row.regime,
          rentPaidAnnual: row.rentPaidAnnual,
          metroCity: row.metroCity,
          priorEmployerIncome: row.priorEmployerIncome,
          priorEmployerTds: row.priorEmployerTds,
          otherIncome: row.otherIncome,
          housePropertyLoss: row.housePropertyLoss,
          declarations: row.declarations,
        },
        rule: {
          // Regime selects the whole schedule: an OLD-regime employee must not
          // be certified against the NEW slab table or NEW standard deduction.
          slabs: row.regime === "OLD" ? (tdsConfig.oldSlabs ?? tdsConfig.slabs) : tdsConfig.slabs,
          standardDeductionAnnual:
            row.regime === "OLD"
              ? (tdsConfig.oldStandardDeductionAnnual ?? tdsConfig.standardDeductionAnnual)
              : tdsConfig.standardDeductionAnnual,
          cessRate: tdsConfig.cessRate,
          surchargeSlabs:
            row.regime === "OLD"
              ? (tdsConfig.oldSurchargeSlabs ?? tdsConfig.surchargeSlabs)
              : tdsConfig.surchargeSlabs,
          marginalRelief: tdsConfig.marginalRelief,
          rebateLimitAnnual:
            row.regime === "OLD" ? (tdsConfig.oldRebateLimitAnnual ?? 0) : (tdsConfig.rebateLimitAnnual ?? 0),
          rebateMaxAmount:
            row.regime === "OLD" ? (tdsConfig.oldRebateMaxAmount ?? 0) : (tdsConfig.rebateMaxAmount ?? 0),
          rebateMarginalRelief: row.regime === "OLD" ? false : tdsConfig.rebateMarginalRelief,
          seniorBasicExemptionAnnual: tdsConfig.seniorBasicExemptionAnnual,
          verySeniorBasicExemptionAnnual: tdsConfig.verySeniorBasicExemptionAnnual,
        },
      })
    : null;

  const doc = computation ? (
    <Form16Document
      row={row}
      financialYear={financialYear}
      employer={settingsQ.data?.statutory ?? null}
      computation={computation}
    />
  ) : null;

  return (
    <>
      <style>{`
        #print-form16-portal { display: none; }
        @media print {
          body.form16-printing > *:not(#print-form16-portal) { display: none !important; }
          body.form16-printing #print-form16-portal { display: block !important; }
        }
      `}</style>
      {printing && doc && typeof document !== "undefined" && createPortal(<div id="print-form16-portal">{doc}</div>, document.body)}
      <Dialog open onOpenChange={(o) => !o && onClose()}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-3xl">
          <DialogHeader>
            <DialogTitle>
              {certificateForFinancialYear(financialYear)?.formLabel ?? "Form 16"} · supporting computation
            </DialogTitle>
            <DialogDescription>
              {row.employeeName} · {financialYear} · figures from payslips and the tax profile. Supporting
              computation only — the statutory certificate is the TRACES-issued document published under
              TDS Certificates.
            </DialogDescription>
          </DialogHeader>
          <div className="rounded-lg border bg-card p-4">
            {settingsQ.isLoading || rulesQ.isLoading ? (
              <p className="text-sm text-muted-foreground">Loading statutory configuration…</p>
            ) : doc ? (
              doc
            ) : (
              <div className="space-y-2">
                <p className="text-sm text-destructive">
                  Statutory configuration could not be loaded. The certificate is not generated from default rates.
                </p>
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => {
                    void settingsQ.refetch();
                    void rulesQ.refetch();
                  }}
                >
                  Retry
                </Button>
              </div>
            )}
          </div>
          <div className="flex justify-end">
            <Button onClick={() => setPrinting(true)} disabled={!doc}>
              <Printer className="mr-1.5 h-4 w-4" /> Print computation
            </Button>
          </div>
        </DialogContent>
      </Dialog>
    </>
  );
}

function Form16Document({
  row, financialYear, employer, computation,
}: {
  row: AnnexureTwoRow;
  financialYear: string;
  employer: StatutoryProfileDTO | null;
  computation: ReturnType<typeof computeForm16>;
}) {
  return (
    <div className="space-y-4 text-xs leading-relaxed text-foreground">
      <div className="border-b pb-3">
        <p className="text-base font-semibold">{employer?.legalName ?? "Employer"}</p>
        <p className="text-muted-foreground">
          {[employer?.addressLine, employer?.city, employer?.state, employer?.pincode].filter(Boolean).join(", ") || "Registered address not configured"}
        </p>
        <p className="font-mono text-2xs text-muted-foreground">
          PAN: {employer?.pan ?? "—"} · TAN: {employer?.tan ?? "—"}
        </p>
      </div>

      <div className="text-center">
        <p className="text-sm font-semibold uppercase tracking-wide">
          {certificateForFinancialYear(financialYear)?.formLabel ?? "Form 16"} ·{" "}
          {certificateForFinancialYear(financialYear)?.computationPartLabel ?? "Part B supporting computation"}
        </p>
        <p className="text-muted-foreground">Salary paid and tax deducted at source — supporting computation · FY {financialYear}</p>
      </div>

      <div className="overflow-hidden rounded-lg border border-border/80">
        <table className="w-full">
          <tbody>
            <Row label="Employee name" value={row.employeeName} />
            <Row label="Employee code" value={row.employeeCode} mono />
            <Row label="PAN" value={row.pan ?? "Not provided"} mono />
            <Row label="Tax regime" value={computation.regime === "NEW" ? "New regime (s.202)" : "Old regime (opt-out)"} />
          </tbody>
        </table>
      </div>

      <Block title="1. Income from salary">
        <Row label="Gross salary" value={inr(computation.grossSalary)} />
        <Row label="HRA exemption (Sch. III, Entry 11)" value={`(${inr(computation.totalExemptions)})`} />
        <Row label="Standard deduction u/s 19" value={`(${inr(computation.standardDeduction)})`} />
        <Row label="Professional tax u/s 19" value={`(${inr(computation.professionalTax)})`} />
        <Row label="Income from salary" value={inr(computation.incomeFromSalary)} strong />
      </Block>

      <Block title="2. Deductions from total income">
        {computation.chapterVIA.length === 0 ? (
          <tr className="border-b border-dashed border-border/70">
            <td colSpan={2} className="px-3 py-1.5 text-muted-foreground">
              None declared{computation.regime === "NEW" ? " (not allowed in the new regime)" : ""}.
            </td>
          </tr>
        ) : (
          computation.chapterVIA.map((c) => <Row key={c.section} label={`Section ${c.section}`} value={inr(c.amount)} />)
        )}
        <Row label="Total Chapter VI-A" value={inr(computation.totalChapterVIA)} strong />
      </Block>

      <Block title="3. Other income">
        <Row label="Prior employer salary" value={inr(computation.priorEmployerIncome)} />
        <Row label="Other income" value={inr(computation.otherIncome)} />
        <Row label="House property loss" value={`(${inr(computation.housePropertyLoss)})`} />
      </Block>

      <Block title="4. Tax computation">
        <Row label="Total taxable income" value={inr(computation.totalIncome)} strong />
        <Row label="Tax on total income" value={inr(computation.taxBeforeRebate)} />
        <Row label="Rebate on total income" value={inr(computation.rebate)} />
        <Row label="Surcharge" value={inr(computation.surcharge)} />
        <Row label="Health & education cess" value={inr(computation.cess)} />
        <Row label="Total tax liability" value={inr(computation.totalTax)} strong />
        <Row label="TDS by current employer" value={inr(computation.tdsCurrentEmployer)} />
        <Row label="TDS by prior employer" value={inr(computation.tdsPriorEmployer)} />
        <Row label="Balance payable / (refundable)" value={inr(computation.balancePayable)} strong />
      </Block>

      <p className="border-t pt-3 text-xs text-muted-foreground">
        Supporting computation generated by WorkZen HR from payslips and the tax profile — this is NOT the
        statutory certificate. Slabs, standard deduction, rebate, surcharge and cess follow the tenant&apos;s
        PayrollRule configuration for the tax year. The legally valid {certificateForFinancialYear(financialYear)?.formLabel ?? "Form 16"}
        is generated on TRACES after the {certificateForFinancialYear(financialYear)?.statementLabel ?? "Form 24Q"} statement is
        processed; the employer downloads it there, authenticates it, and publishes it under TDS Certificates.
      </p>
    </div>
  );
}

function Block({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="overflow-hidden rounded-lg border border-border/80">
      <div className="border-b bg-surface-sunken px-3 py-1.5">
        <p className="text-2xs font-semibold uppercase tracking-wider text-muted-foreground">{title}</p>
      </div>
      <table className="w-full"><tbody>{children}</tbody></table>
    </div>
  );
}

function Row({ label, value, strong, mono }: { label: string; value: string; strong?: boolean; mono?: boolean }) {
  return (
    <tr className={`border-b border-dashed border-border/70 last:border-0 ${strong ? "bg-muted/30" : ""}`}>
      <td className={`px-3 py-1.5 ${strong ? "font-semibold text-foreground" : "text-muted-foreground"}`}>{label}</td>
      <td className={`px-3 py-1.5 text-right tabular-nums ${strong ? "font-semibold text-foreground" : ""} ${mono ? "font-mono" : ""}`}>{value}</td>
    </tr>
  );
}
