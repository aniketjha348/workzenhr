// WorkZen HR — Onboarding & Exit: shared exit constants. Split from
// ExitsTab.tsx (behavior-preserving refactor). Pure module (no
// hooks/browser deps); imported by the exits UI files.

import type { ExitRecordDTO } from "@/modules/lifecycle/types";
import { todayStr } from "@/shared/utils/format";
import type { ExitForm } from "./exit-types";

export const EXITS_URL = "/api/v1/tenant/lifecycle/exits";
/** "YYYY-MM-DD" + n days (UTC-safe, mirrors the server's date math). */
function addDaysStr(dateStr: string, days: number): string {
  const [y, m, d] = dateStr.split("-").map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + days));
  return `${dt.getUTCFullYear()}-${String(dt.getUTCMonth() + 1).padStart(2, "0")}-${String(dt.getUTCDate()).padStart(2, "0")}`;
}

export const EXIT_TYPES = ["RESIGNATION", "TERMINATION", "CONTRACT_END", "RETIREMENT"] as const;

export const EXIT_TYPE_LABELS: Record<string, string> = {
  RESIGNATION: "Resignation",
  TERMINATION: "Termination",
  CONTRACT_END: "Contract end",
  RETIREMENT: "Retirement",
};

export function exitTypeLabel(type: string): string {
  return EXIT_TYPE_LABELS[type] ?? type.replace(/_/g, " ").toLowerCase();
}

export const EMPTY_EXIT_ROWS: ExitRecordDTO[] = [];
export const exitRowKey = (r: ExitRecordDTO) => r.id;

export function EMPTY_EXIT_FORM(): ExitForm {
  return {
    employeeId: "",
    type: "RESIGNATION",
    reason: "",
    noticeDate: todayStr(),
    lastWorkingDate: addDaysStr(todayStr(), 30),
    notes: "",
  };
}
