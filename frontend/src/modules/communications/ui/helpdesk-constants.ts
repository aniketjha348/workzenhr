// Helpdesk ticket category tokens — mirrors TICKET_CATEGORIES in the
// server validators (`validators/helpdesk.schema`). Split from
// `helpdesk-bits.tsx` per plan section 6 (Wave 4); lives in `ui/` per the §13
// skeleton (no `lib/` folder in module targets).
import { statusLabel } from "@/shared/utils/format";

// Mirrors TICKET_CATEGORIES in /api/v1/tenant/helpdesk/route.ts.
export const TICKET_CATEGORIES = ["GENERAL", "PAYROLL", "LEAVE", "IT", "HR_POLICY", "FACILITIES"] as const;

export const CATEGORY_LABELS: Record<string, string> = {
  GENERAL: "General",
  PAYROLL: "Payroll",
  LEAVE: "Leave",
  IT: "IT",
  HR_POLICY: "HR policy",
  FACILITIES: "Facilities",
};

export function categoryLabel(value: string): string {
  return CATEGORY_LABELS[value] ?? statusLabel(value);
}
