// Year-aware TDS certificate naming (salary, employer → employee).
//
// Income-tax Act 2025 (from 1 Apr 2026 / TY2026-27) replaces Form 16 with
// Form 130 under s.395(4)(b) read with Rule 215 of the Income-tax Rules, 2026;
// the quarterly statement Form 24Q becomes Form 138. FY2025-26 and earlier
// still follow Form 16 / Form 24Q. Our own computation statement is always a
// SUPPORTING computation — the legally valid certificate is the one the
// employer downloads from TRACES after Form 138/24Q processing (official
// Form 130 FAQs); the product never issues an offline-generated certificate.

export interface TaxCertificateNaming {
  /** "16" | "130" (stored on the issuance record). */
  formNumber: string;
  formLabel: string;
  /** Quarterly statement the certificate is generated against. */
  statementForm: string;
  statementLabel: string;
  /** What our in-product computation statement represents for this year. */
  computationPartLabel: string;
}

const FY_RE = /^(\d{4})-(\d{2})$/;

/** Strict "YYYY-YY" with the second year = first + 1 (mod 100). */
export function isValidFinancialYear(fy: string | null | undefined): boolean {
  if (!fy) return false;
  const m = FY_RE.exec(fy);
  if (!m) return false;
  return Number(m[2]) === (Number(m[1]) + 1) % 100;
}

/** Certificate naming for a financial year ("YYYY-YY"); undefined if malformed. */
export function certificateForFinancialYear(fy: string | null | undefined): TaxCertificateNaming | undefined {
  if (!isValidFinancialYear(fy)) return undefined;
  const startYear = Number(FY_RE.exec(fy!)![1]);
  if (startYear >= 2026) {
    return {
      formNumber: "130",
      formLabel: "Form 130",
      statementForm: "138",
      statementLabel: "Form 138",
      computationPartLabel: "Part C Annexure-I supporting computation",
    };
  }
  return {
    formNumber: "16",
    formLabel: "Form 16",
    statementForm: "24Q",
    statementLabel: "Form 24Q",
    computationPartLabel: "Part B supporting computation",
  };
}
