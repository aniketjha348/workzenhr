// WorkZen HR — ESS Home quick actions (#61).
//
// One permission-, feature- and plan-module-aware list of employee-first
// shortcuts. Each entry deep-links to an existing workflow (?action=new opens
// the module's create dialog where supported, otherwise the owning tab), so
// no separate UI-only form is invented. Gating mirrors the sidebar
// (services/navigation.ts) and the topbar Create menu (quick-actions.ts):
// permission first, then module feature flag + plan entitlement.

import {
  CalendarClock,
  CalendarPlus,
  Clock,
  FolderLock,
  House,
  LifeBuoy,
  Receipt,
  Wallet,
  type LucideIcon,
} from "lucide-react";
import { hasPerm } from "@/shared/permissions/permissions";

export type EssQuickActionId =
  | "apply-leave"
  | "apply-wfh"
  | "attendance-correction"
  | "payslip"
  | "helpdesk"
  | "expense"
  | "documents"
  | "schedule";

export interface EssQuickAction {
  id: EssQuickActionId;
  label: string;
  to: string;
  icon: LucideIcon;
  perm?: string;
  feature?: string;
}

const ESS_QUICK_ACTIONS: EssQuickAction[] = [
  {
    id: "apply-leave",
    label: "Apply leave",
    to: "/app/leave?action=new",
    icon: CalendarPlus,
    perm: "leave:request",
    feature: "leave",
  },
  {
    id: "apply-wfh",
    label: "Request WFH",
    to: "/app/attendance?tab=wfh&action=new",
    icon: House,
    perm: "attendance:request_wfh",
    feature: "attendance",
  },
  {
    id: "attendance-correction",
    label: "Attendance correction",
    to: "/app/attendance?tab=corrections&action=new",
    icon: Clock,
    feature: "attendance",
  },
  {
    id: "payslip",
    label: "View payslip",
    to: "/app/payroll?tab=mine",
    icon: Wallet,
    feature: "payroll",
  },
  {
    id: "helpdesk",
    label: "Raise helpdesk ticket",
    to: "/app/helpdesk?action=new",
    icon: LifeBuoy,
    perm: "helpdesk:request",
  },
  {
    id: "expense",
    label: "Submit expense",
    to: "/app/expenses?action=new",
    icon: Receipt,
    perm: "expenses:request",
  },
  {
    id: "documents",
    label: "My documents",
    to: "/app/documents",
    icon: FolderLock,
    feature: "documents",
  },
  {
    id: "schedule",
    label: "My schedule",
    to: "/app/attendance?tab=my-schedule",
    icon: CalendarClock,
    feature: "attendance",
  },
];

export function essQuickActionsFor(
  permissions: string[],
  features: Record<string, boolean> = {},
  planModules: string[] = []
): EssQuickAction[] {
  return ESS_QUICK_ACTIONS.filter((action) => {
    if (action.perm && !hasPerm(permissions, action.perm)) return false;
    if (action.feature) {
      if (features[action.feature] === false) return false;
      if (!planModules.includes(action.feature)) return false;
    }
    return true;
  });
}

export { ESS_QUICK_ACTIONS };
