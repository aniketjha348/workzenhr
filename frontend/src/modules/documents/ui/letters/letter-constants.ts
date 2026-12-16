// Letters — shared constants extracted from `letters-bits.tsx` (plan §6
// split): letter kinds + badge metadata, the placeholder catalog, and the
// pure body-substitution helper the template preview mirrors server-side.
// Pure module (no hooks/browser deps); imported by the letters UI files.

export const LETTER_KINDS = [
  "EXPERIENCE",
  "RELIEVING",
  "EMPLOYMENT_PROOF",
  "ADDRESS_PROOF",
  "SALARY_PROOF",
  "CUSTOM",
] as const;

export const KIND_META: Record<string, { label: string; className: string }> = {
  EXPERIENCE: {
    label: "Experience",
    className: "bg-info-subtle text-info border-info/25",
  },
  RELIEVING: {
    label: "Relieving",
    className: "bg-info-subtle text-info border-info/25",
  },
  EMPLOYMENT_PROOF: {
    label: "Employment proof",
    className: "bg-warning-subtle text-warning border-warning/30",
  },
  ADDRESS_PROOF: {
    label: "Address proof",
    className: "bg-info-subtle text-info border-info/25",
  },
  SALARY_PROOF: {
    label: "Salary proof",
    className: "bg-success-subtle text-success border-success/25",
  },
  CUSTOM: {
    label: "Custom",
    className: "bg-neutral-subtle text-neutral-foreground border-border",
  },
};

export function kindLabel(kind: string): string {
  return KIND_META[kind]?.label ?? kind.replace(/_/g, " ").toLowerCase();
}

// ---------- Placeholders (resolved server-side at issue time) ----------

export const LETTER_PLACEHOLDERS: { token: string; hint: string }[] = [
  { token: "employeeName", hint: "Employee full name" },
  { token: "employeeCode", hint: "Employee code" },
  { token: "designation", hint: "Designation title" },
  { token: "department", hint: "Department name" },
  { token: "joiningDate", hint: "Joining date" },
  { token: "exitDate", hint: "Exit date, or Present" },
  { token: "managerName", hint: "Reporting manager" },
  { token: "companyName", hint: "Workspace name" },
  { token: "date", hint: "Issue date" },
  { token: "salaryMonthly", hint: "Monthly salary (INR)" },
  { token: "serialNumber", hint: "Letter serial number" },
];

/** Mirrors the server-side renderer: unknown placeholders are left untouched. */
export function substituteLetterBody(body: string, values: Record<string, string>): string {
  return body.replace(/\{\{(\w+)\}\}/g, (match, key: string) => (key in values ? values[key] : match));
}
