// WorkZen HR — shared quick-create destinations.
//
// One definition feeds both the dashboard quick-action tiles and the topbar
// Create menu, so the two entry points can never drift apart. Items are
// filtered the same way as the sidebar: permission first, then module feature
// + plan entitlement.
import {
  CalendarPlus,
  ClipboardList,
  House,
  Megaphone,
  UserPlus,
  UserRoundPlus,
  Wallet,
  type LucideIcon,
} from "lucide-react";
import { hasPerm } from "@/shared/permissions/permissions";

export interface QuickAction {
  label: string;
  description: string;
  to: string;
  icon: LucideIcon;
  perm?: string;
  /** Plan module key; filtered against features + planModules. */
  feature?: string;
}

const QUICK_ACTIONS: QuickAction[] = [
  {
    label: "Add employee",
    description: "Create an employee record",
    to: "/app/employees?action=new",
    icon: UserPlus,
    perm: "employees:write",
  },
  {
    label: "Run payroll",
    description: "Start a payroll run",
    to: "/app/payroll?action=new",
    icon: Wallet,
    perm: "payroll:process",
    feature: "payroll",
  },
  {
    label: "New announcement",
    description: "Post a company update",
    to: "/app/announcements",
    icon: Megaphone,
    perm: "announcements:write",
  },
  {
    label: "New survey",
    description: "Run an eNPS or pulse survey",
    to: "/app/surveys",
    icon: ClipboardList,
    perm: "surveys:manage",
  },
  {
    label: "Add candidate",
    description: "Create a recruitment pipeline entry",
    to: "/app/recruitment?action=new",
    icon: UserRoundPlus,
    perm: "recruitment:write",
    feature: "recruitment",
  },
  {
    label: "Request leave",
    description: "Apply for time off",
    to: "/app/leave?action=new",
    icon: CalendarPlus,
    // Must mirror LeavePage's `canRequest` gate and the sidebar's Leave
    // module entitlement, or users without leave access get a dead action.
    perm: "leave:request",
    feature: "leave",
  },
  {
    label: "Request WFH",
    description: "Ask to work from home",
    to: "/app/attendance?tab=wfh&action=new",
    icon: House,
    perm: "attendance:request_wfh",
    feature: "attendance",
  },
];

export function quickActionsFor(
  permissions: string[],
  features: Record<string, boolean> = {},
  planModules: string[] = [],
): QuickAction[] {
  return QUICK_ACTIONS.filter((action) => {
    if (action.perm && !hasPerm(permissions, action.perm)) return false;
    if (action.feature) {
      if (features[action.feature] === false) return false;
      if (!planModules.includes(action.feature)) return false;
    }
    return true;
  });
}
