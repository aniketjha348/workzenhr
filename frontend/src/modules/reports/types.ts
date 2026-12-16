// Reports module DTOs — the report interfaces formerly defined locally in
// `src/components/tenant/pages/reports.tsx`, moved verbatim (Wave 17, plan
// §5.10/§13.2 `reporting`→`reports`). `@/lib/types` is not edited in this
// wave. These names intentionally match the per-report subcomponents in
// `ui/ReportsPage.tsx` (type space vs value space), as they did when both
// lived in the page file.

export interface HeadcountReport {
  chart: { month: string; headcount: number; joins: number; exits: number }[];
  byDepartment: { name: string; count: number }[];
  summary: { current: number; joinsThisYear: number; exitsThisYear: number; attritionRatePct: number };
}

export interface AttendanceReport {
  chart: { date: string; presentPct: number }[];
  byEmployee: { employeeId: string; name: string; present: number; late: number; absent: number; onLeave: number; overtimeMinutes: number }[];
  summary: { presentDays: number; lateDays: number; absentDays: number; onLeaveDays: number; overtimeMinutes: number };
}

export interface LeaveReport {
  byType: { name: string; requests: number; days: number }[];
  byMonth: { month: number; days: number }[];
  pending: number;
}

export interface PayrollReport {
  byMonth: { month: number; gross: number; deductions: number; net: number; employees: number }[];
  summary: { totalNetYTD: number; avgMonthly: number; runs: number };
}

export interface AttritionReport {
  chart: { month: string; exits: number }[];
  byDepartment: { name: string; exits: number }[];
  summary: { exits12m: number; avgTenureMonths: number };
}

export interface RecruitmentReport {
  funnel: { stage: string; count: number }[];
  timeToHire: { jobTitle: string; days: number }[];
  sources: { source: string; count: number }[];
}

// Moved verbatim from src/lib/types.ts (W23, plan §6 Global search → reports).
export interface GlobalSearchResult {
  employees: { id: string; name: string; employeeCode: string; designationTitle: string | null }[];
  announcements: { id: string; title: string; priority: string }[];
  documents: { id: string; name: string; category: string }[];
  jobs: { id: string; title: string; status: string }[];
}
