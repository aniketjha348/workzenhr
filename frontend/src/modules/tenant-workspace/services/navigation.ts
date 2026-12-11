// Extracted from tenant-app.tsx in Wave 20 (plan sections 4/6:
// NAV -> tenant-workspace navigation, breaking the tenant-app <-
// command-palette-body cycle; section 13.1 dissolves lib/ into
// services/, so this lands in services/navigation.ts).
import {
  LayoutDashboard, Users, Network, Clock, CalendarDays, Wallet, UserPlus, Target,
  Megaphone, FolderLock, BarChart3, Settings, UserRound, ClipboardCheck, Receipt,
  Laptop, FileText, LifeBuoy, Vote, ListChecks, Bell,
} from "lucide-react";

export interface NavItem {
  label: string;
  to: string;
  icon: typeof Users;
  perm?: string;
  feature?: string;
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
      { label: "My Workspace", to: "/app/ess", icon: UserRound },
    ],
  },
  {
    group: "People",
    items: [
      { label: "Employees", to: "/app/employees", icon: Users, perm: "employees:read" },
      { label: "Onboarding & Exit", to: "/app/lifecycle", icon: ClipboardCheck, perm: "lifecycle:manage" },
      { label: "Organization", to: "/app/organization", icon: Network, perm: "org:read" },
    ],
  },
  {
    group: "Time",
    items: [
      { label: "Attendance", to: "/app/attendance", icon: Clock, feature: "attendance" },
      { label: "Leave", to: "/app/leave", icon: CalendarDays, feature: "leave" },
    ],
  },
  {
    group: "Finance",
    items: [
      { label: "Payroll", to: "/app/payroll", icon: Wallet, feature: "payroll" },
      { label: "Expenses", to: "/app/expenses", icon: Receipt },
    ],
  },
  {
    group: "Talent",
    items: [
      { label: "Recruitment", to: "/app/recruitment", icon: UserPlus, perm: "recruitment:read", feature: "recruitment" },
      { label: "Performance", to: "/app/performance", icon: Target, feature: "performance" },
    ],
  },
  {
    group: "Workplace",
    items: [
      { label: "Announcements", to: "/app/announcements", icon: Megaphone },
      { label: "Documents", to: "/app/documents", icon: FolderLock, feature: "documents" },
      { label: "Assets", to: "/app/assets", icon: Laptop, perm: "assets:read" },
      { label: "Letters", to: "/app/letters", icon: FileText },
      { label: "Helpdesk", to: "/app/helpdesk", icon: LifeBuoy, perm: "helpdesk:request" },
      { label: "Polls", to: "/app/polls", icon: Vote, perm: "polls:vote" },
      { label: "Notifications", to: "/app/notifications", icon: Bell },
    ],
  },
  {
    group: "Insights",
    items: [{ label: "Reports", to: "/app/reports", icon: BarChart3, perm: "reports:read", feature: "reports" }],
  },
  {
    group: "Configure",
    items: [
      { label: "Approvals", to: "/app/approvals", icon: ListChecks },
      { label: "Settings", to: "/app/settings", icon: Settings },
    ],
  },
];
