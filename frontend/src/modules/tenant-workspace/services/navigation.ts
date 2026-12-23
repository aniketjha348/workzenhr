// Extracted from tenant-app.tsx in Wave 20 (plan sections 4/6:
// NAV -> tenant-workspace navigation, breaking the tenant-app <- command-palette-body cycle; section 13.1 dissolves lib/ into services/, so this lands in services/navigation.ts).
//
// #117 regroup: the old "Workspace" group was a seven-item grab bag. The
// sidebar now follows the work people do:
//   Overview          - personal landing + notifications
//   People & Culture  - directory, org, announcements, polls, surveys
//   Time & Talent     - attendance, leave, hiring, performance
//   Operations & Pay  - payroll, expenses, approvals, reports
//   Workplace         - documents, letters, assets, helpdesk
//   Admin             - integrations + settings
import {
  LayoutDashboard, Users, Network, Clock, CalendarDays, Wallet, UserPlus, Target,
  Megaphone, FolderLock, BarChart3, Settings, UserRound, ClipboardCheck, Receipt,
  Laptop, FileText, LifeBuoy, Vote, ListChecks, Bell, Plug, Inbox, ClipboardList,
  MessageSquare, Palette, IdCard, CreditCard,
} from "lucide-react";
import { hasPerm } from "@/shared/permissions/permissions";

export interface NavItem {
  label: string;
  to: string;
  icon?: typeof Users;
  /** Visible only when the user holds this permission. */
  perm?: string;
  /** Visible when the user holds at least one of these permissions. */
  anyPerm?: string[];
  feature?: string;
  /** Developer/design surface; hidden from production navigation. */
  devOnly?: boolean;
  /** Optional nested sub-items rendered inside an expandable accordion tree. */
  children?: NavItem[];
}
export interface NavGroup {
  group: string;
  items: NavItem[];
}

// Sidebar destinations — also rendered by the command palette (command-palette.tsx).
export const NAV: NavGroup[] = [
  {
    group: "Overview",
    items: [
      { label: "Dashboard", to: "/app/dashboard", icon: LayoutDashboard, perm: "employees:read" },
      {
        label: "My Workspace",
        to: "/app/ess",
        icon: UserRound,
        children: [
          { label: "Self Service", to: "/app/ess", perm: "ess:access" },
          { label: "My Profile & Photo", to: "/app/account" },
          { label: "My Attendance", to: "/app/attendance?tab=me", feature: "attendance" },
          { label: "My Leave", to: "/app/leave?tab=my", feature: "leave" },
        ],
      },
      // Unified Inbox (#63): notifications + approvals routed to me.
      { label: "Inbox", to: "/app/inbox", icon: Inbox },
      { label: "Notifications", to: "/app/notifications", icon: Bell },
    ],
  },
  {
    group: "People & Culture",
    items: [
      { label: "Employees", to: "/app/employees", icon: Users, perm: "employees:read" },
      { label: "ID Cards", to: "/app/id-cards", icon: IdCard, perm: "employees:read" },
      { label: "Onboarding & Exit", to: "/app/lifecycle", icon: ClipboardCheck, perm: "lifecycle:manage" },
      { label: "Organization", to: "/app/organization", icon: Network, perm: "org:read" },
      { label: "Team feed", to: "/app/feed", icon: MessageSquare, perm: "announcements:read" },
      { label: "Announcements", to: "/app/announcements", icon: Megaphone, perm: "announcements:read" },
      { label: "Polls", to: "/app/polls", icon: Vote, perm: "polls:vote" },
      { label: "Surveys", to: "/app/surveys", icon: ClipboardList, perm: "surveys:respond" },
    ],
  },
  {
    group: "Time & Talent",
    items: [
      {
        label: "Attendance",
        to: "/app/attendance",
        icon: Clock,
        feature: "attendance",
        children: [
          { label: "Today", to: "/app/attendance?tab=today", perm: "attendance:read_all" },
          { label: "Records", to: "/app/attendance?tab=records" },
          { label: "My Attendance", to: "/app/attendance?tab=me" },
          { label: "Work from Home", to: "/app/attendance?tab=wfh", anyPerm: ["attendance:request_wfh", "attendance:approve_wfh"] },
          { label: "Corrections", to: "/app/attendance?tab=corrections" },
          { label: "Shift Swaps", to: "/app/attendance?tab=shift-swaps" },
          { label: "Shifts", to: "/app/attendance?tab=shifts", perm: "attendance:manage_shifts" },
          { label: "Holidays", to: "/app/attendance?tab=holidays", perm: "attendance:manage_holidays" },
          { label: "Biometric", to: "/app/attendance?tab=biometric", perm: "attendance:manage_devices" },
        ],
      },
      {
        label: "Leave",
        to: "/app/leave",
        icon: CalendarDays,
        feature: "leave",
        children: [
          { label: "My Leave", to: "/app/leave?tab=my" },
          { label: "Approvals", to: "/app/leave?tab=approvals", perm: "leave:approve" },
          { label: "Team Calendar", to: "/app/leave?tab=calendar", perm: "leave:read_all" },
          { label: "Leave Types", to: "/app/leave?tab=types", perm: "leave:manage_types" },
        ],
      },
      {
        label: "Recruitment",
        to: "/app/recruitment",
        icon: UserPlus,
        perm: "recruitment:read",
        feature: "recruitment",
        children: [
          { label: "Pipeline", to: "/app/recruitment?tab=pipeline" },
          { label: "Openings", to: "/app/recruitment?tab=openings" },
          { label: "Requisitions", to: "/app/recruitment?tab=requisitions" },
          { label: "Interviews", to: "/app/recruitment?tab=interviews" },
          { label: "Analytics", to: "/app/recruitment?tab=analytics" },
        ],
      },
      {
        label: "Performance",
        to: "/app/performance",
        icon: Target,
        feature: "performance",
        children: [
          { label: "Reviews", to: "/app/performance?tab=reviews" },
          { label: "Goals", to: "/app/performance?tab=goals" },
          { label: "Cycles", to: "/app/performance?tab=cycles" },
          { label: "PIPs", to: "/app/performance?tab=pips" },
        ],
      },
    ],
  },
  {
    group: "Operations & Pay",
    items: [
      {
        label: "Payroll",
        to: "/app/payroll",
        icon: Wallet,
        feature: "payroll",
        children: [
          { label: "Payroll Runs", to: "/app/payroll?tab=runs", perm: "payroll:read_all" },
          { label: "My Payslips", to: "/app/payroll?tab=mine" },
          { label: "Salary Structures", to: "/app/payroll?tab=structures", perm: "payroll:read_all" },
          { label: "TDS & Tax", to: "/app/payroll?tab=tds", perm: "payroll:read_all" },
          { label: "Loans & Advances", to: "/app/payroll?tab=loans", perm: "payroll:read_all" },
          { label: "Contractors", to: "/app/payroll?tab=contractors", perm: "payroll:read_all" },
        ],
      },
      {
        label: "Expenses",
        to: "/app/expenses",
        icon: Receipt,
        anyPerm: ["expenses:request", "expenses:approve", "expenses:read_all"],
      },
      {
        label: "Approvals",
        to: "/app/approvals",
        icon: ListChecks,
        anyPerm: [
          "approvals:manage",
          "leave:approve",
          "expenses:approve",
          "attendance:approve_corrections",
          "payroll:approve",
        ],
      },
      {
        label: "Reports",
        to: "/app/reports",
        icon: BarChart3,
        perm: "reports:read",
        feature: "reports",
        children: [
          { label: "Library", to: "/app/reports?tab=library" },
          { label: "Builder", to: "/app/reports?tab=builder" },
          { label: "Saved Reports", to: "/app/reports?tab=saved" },
          { label: "Export Audit", to: "/app/reports?tab=audit" },
        ],
      },
    ],
  },
  {
    group: "Workplace",
    items: [
      { label: "Documents", to: "/app/documents", icon: FolderLock, feature: "documents" },
      { label: "Letters", to: "/app/letters", icon: FileText, anyPerm: ["letters:request", "letters:manage"] },
      { label: "Assets", to: "/app/assets", icon: Laptop, perm: "assets:read" },
      { label: "Helpdesk", to: "/app/helpdesk", icon: LifeBuoy, anyPerm: ["helpdesk:request", "helpdesk:manage"] },
    ],
  },
  {
    group: "Admin",
    items: [
      {
        label: "Billing",
        to: "/app/billing",
        icon: CreditCard,
        perm: "billing:manage",
      },
      {
        label: "Integrations",
        to: "/app/integrations",
        icon: Plug,
        anyPerm: ["attendance:manage_devices", "notifications:manage_webhooks"],
      },
      {
        label: "Settings",
        to: "/app/settings",
        icon: Settings,
        anyPerm: ["settings:manage", "roles:manage", "audit:read"],
        children: [
          { label: "Organization", to: "/app/settings?tab=organization", perm: "settings:manage" },
          { label: "Roles & Permissions", to: "/app/settings?tab=roles", perm: "roles:manage" },
          { label: "Audit Log", to: "/app/settings?tab=audit", perm: "audit:read" },
        ],
      },
      { label: "UI Kit", to: "/app/ui-kit", icon: Palette, devOnly: true },
    ],
  },
];

export interface NavFilterContext {
  permissions: readonly string[];
  features?: Record<string, boolean>;
  planModules?: readonly string[];
  /** Show developer-only destinations (UI Kit). Defaults to non-production. */
  devTools?: boolean;
}

/** Visibility rule for one navigation item: perm/anyPerm + feature + plan. */
export function isNavItemVisible(item: NavItem, context: NavFilterContext): boolean {
  const permissions = [...context.permissions];
  const devTools =
    context.devTools ?? (typeof process !== "undefined" && process.env.NODE_ENV !== "production");
  if (item.devOnly && !devTools) return false;
  if (item.perm && !hasPerm(permissions, item.perm)) return false;
  if (item.anyPerm && !item.anyPerm.some((perm) => hasPerm(permissions, perm))) return false;
  if (item.feature) {
    const features = context.features ?? {};
    const planModules = context.planModules ?? [];
    if (features[item.feature] === false) return false;
    if (!planModules.includes(item.feature)) return false;
  }
  return true;
}

/**
 * Filter the sidebar/command-palette tree with the same rules everywhere.
 * A parent with `children` is hidden when every child is filtered out, so a
 * dead expandable section never renders.
 */
export function visibleNavGroups(groups: NavGroup[], context: NavFilterContext): NavGroup[] {
  return groups
    .map((group) => {
      const items: NavItem[] = [];
      for (const item of group.items) {
        if (!isNavItemVisible(item, context)) continue;
        if (item.children && item.children.length > 0) {
          const children = item.children.filter((child) => isNavItemVisible(child, context));
          if (children.length === 0) continue;
          items.push({ ...item, children });
        } else {
          items.push(item);
        }
      }
      return { ...group, items };
    })
    .filter((group) => group.items.length > 0);
}
