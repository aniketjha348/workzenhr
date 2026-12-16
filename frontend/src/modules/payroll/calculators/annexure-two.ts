// WorkZen HR — Annexure II (Form 24Q/138 Q4) data assembly.
//
// Aggregates the financial year's payslips with the employee's tax profile
// (regime, exemptions, prior-employer data, declarations). It assembles the
// filing inputs; it does NOT compute the final tax liability (that needs the
// CA-verified slab/regime configuration and YTD true-up, tracked separately).
import { csvEscape } from "@/shared/utils/csv";
import { CHAPTER_VIA_CAPS } from "./chapter-vi-a";

export interface TaxProfileValues {
  regime: "NEW" | "OLD";
  rentPaidAnnual: number;
  metroCity: boolean;
  priorEmployerIncome: number;
  priorEmployerTds: number;
  otherIncome: number;
  housePropertyLoss: number;
  declarations: Record<string, number>;
}

export const EMPTY_TAX_PROFILE: TaxProfileValues = {
  regime: "NEW",
  rentPaidAnnual: 0,
  metroCity: false,
  priorEmployerIncome: 0,
  priorEmployerTds: 0,
  otherIncome: 0,
  housePropertyLoss: 0,
  declarations: {},
};

export interface AnnexureTwoEmployee {
  id: string;
  employeeCode: string;
  name: string;
  pan: string | null;
  /** Employee date of birth ("YYYY-MM-DD") — drives Form 16 senior flags. */
  dateOfBirth?: string | null;
}

export interface AnnualPay {
  gross: number;
  basic: number;
  hra: number;
  allowances: number;
  pfEmployee: number;
  professionalTax: number;
  tds: number;
}

export interface AnnexureTwoRow extends TaxProfileValues {
  employeeId: string;
  employeeCode: string;
  employeeName: string;
  pan: string | null;
  dateOfBirth: string | null;
  hasProfile: boolean;
  grossSalary: number;
  basic: number;
  hra: number;
  allowances: number;
  pfEmployee: number;
  professionalTax: number;
  tdsDeducted: number;
  flags: string[];
}

const PAN_RE = /^[A-Z]{5}\d{4}[A-Z]$/;
const round2 = (n: number) => Math.round(n * 100) / 100;

const zeroPay = (): AnnualPay => ({
  gross: 0, basic: 0, hra: 0, allowances: 0, pfEmployee: 0, professionalTax: 0, tds: 0,
});

/** Sum the payslip rows of one employee into a single annual figure. */
export function sumAnnualPay(rows: Partial<AnnualPay>[]): AnnualPay {
  return rows.reduce<AnnualPay>(
    (acc, r) => ({
      gross: acc.gross + (r.gross ?? 0),
      basic: acc.basic + (r.basic ?? 0),
      hra: acc.hra + (r.hra ?? 0),
      allowances: acc.allowances + (r.allowances ?? 0),
      pfEmployee: acc.pfEmployee + (r.pfEmployee ?? 0),
      professionalTax: acc.professionalTax + (r.professionalTax ?? 0),
      tds: acc.tds + (r.tds ?? 0),
    }),
    zeroPay()
  );
}

export function buildAnnexureTwoRows(input: {
  employees: AnnexureTwoEmployee[];
  profiles: Map<string, TaxProfileValues>;
  annualPay: Map<string, AnnualPay>;
}): AnnexureTwoRow[] {
  return input.employees
    .map((e) => {
      const profile = input.profiles.get(e.id);
      const pay = input.annualPay.get(e.id) ?? zeroPay();
      const values = profile ?? EMPTY_TAX_PROFILE;
      const flags: string[] = [];
      if (!e.pan || !PAN_RE.test(e.pan)) flags.push("PAN missing or invalid");
      if (!profile) flags.push("No tax profile");
      if (!input.annualPay.has(e.id)) flags.push("No payslips in the financial year");
      if (values.priorEmployerTds > 0 && values.priorEmployerIncome === 0) flags.push("Prior-employer TDS without income");
      const declared80C = values.declarations["80C"] ?? 0;
      // Only the deductible PF matters: above the 80C aggregate cap the employee
      // cannot declare more, so a maxed declaration is not "below" it.
      const deductiblePf = Math.min(pay.pfEmployee, CHAPTER_VIA_CAPS.section80CAggregate);
      if (declared80C > 0 && declared80C < deductiblePf) flags.push("80C declaration is below the PF contribution");
      return {
        employeeId: e.id,
        employeeCode: e.employeeCode,
        employeeName: e.name,
        pan: e.pan,
        dateOfBirth: e.dateOfBirth ?? null,
        hasProfile: Boolean(profile),
        regime: values.regime,
        rentPaidAnnual: values.rentPaidAnnual,
        metroCity: values.metroCity,
        priorEmployerIncome: values.priorEmployerIncome,
        priorEmployerTds: values.priorEmployerTds,
        otherIncome: values.otherIncome,
        housePropertyLoss: values.housePropertyLoss,
        declarations: values.declarations,
        grossSalary: round2(pay.gross),
        basic: round2(pay.basic),
        hra: round2(pay.hra),
        allowances: round2(pay.allowances),
        pfEmployee: round2(pay.pfEmployee),
        professionalTax: round2(pay.professionalTax),
        tdsDeducted: round2(pay.tds),
        flags,
      };
    })
    .sort((a, b) => a.employeeCode.localeCompare(b.employeeCode));
}

const csvCell = (v: string | number | boolean | null | undefined): string => {
  const s = v === null || v === undefined ? "" : String(v);
  return /[",\r\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
};

export function annexureTwoCsv(rows: AnnexureTwoRow[]): string {
  const header = [
    "Employee code", "Employee name", "PAN", "Regime", "Gross salary", "Basic", "HRA",
    "Allowances", "PF (80C eligible)", "Professional tax", "TDS deducted",
    "Rent paid (annual)", "Metro city", "Prior employer income", "Prior employer TDS",
    "Other income", "House property loss", "Declarations", "Flags",
  ];
  const lines = rows.map((r) =>
    [
      r.employeeCode, r.employeeName, r.pan ?? "", r.regime, r.grossSalary.toFixed(2),
      r.basic.toFixed(2), r.hra.toFixed(2), r.allowances.toFixed(2), r.pfEmployee.toFixed(2),
      r.professionalTax.toFixed(2), r.tdsDeducted.toFixed(2), r.rentPaidAnnual.toFixed(2),
      r.metroCity ? "Yes" : "No", r.priorEmployerIncome.toFixed(2), r.priorEmployerTds.toFixed(2),
      r.otherIncome.toFixed(2), r.housePropertyLoss.toFixed(2),
      JSON.stringify(r.declarations), r.flags.join("; "),
    ]
      .map(csvEscape)
      .join(",")
  );
  return [header.join(","), ...lines].join("\r\n") + "\r\n";
}
