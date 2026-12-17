// Extracted from tenant-app.tsx in Wave 20 (plan sections 4/6:
// NAV -> tenant-workspace navigation, breaking the tenant-app <-
// command-palette-body cycle; section 13.1 dissolves lib/ into
// services/, so this lands in services/navigation.ts).
import {
  LayoutDashboard, Users, Network, Clock, CalendarDays, Wallet, UserPlus, Target,
  Megaphone, FolderLock, BarChart3, Settings, UserRound, ClipboardCheck, Receipt,
  Laptop, FileText, LifeBuoy, Vote, ListChecks, Bell, Plug, Inbox,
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
      // Unified Inbox (#63): notifications + approvals routed to me.
      { label: "Inbox", to: "/app/inbox", icon: Inbox },
    ],
  },
  {
    group: "People & Org",
    items: [
      { label: "Employees", to: "/app/employees", icon: Users, perm: "employees:read" },
      { label: "Onboarding & Exit", to: "/app/lifecycle", icon: ClipboardCheck, perm: "lifecycle:manage" },
      { label: "Organization", to: "/app/organization", icon: Network, perm: "org:read" },
      { label: "Documents", to: "/app/documents", icon: FolderLock, feature: "documents" },
      { label: "Letters", to: "/app/letters", icon: FileText },
    ],
  },
  {
    group: "Time & Talent",
    items: [
      { label: "Attendance", to: "/app/attendance", icon: Clock, feature: "attendance" },
      { label: "Leave", to: "/app/leave", icon: CalendarDays, feature: "leave" },
      { label: "Recruitment", to: "/app/recruitment", icon: UserPlus, perm: "recruitment:read", feature: "recruitment" },
      { label: "Performance", to: "/app/performance", icon: Target, feature: "performance" },
    ],
  },
  {
    group: "Operations & Pay",
    items: [
      { label: "Payroll", to: "/app/payroll", icon: Wallet, feature: "payroll" },
      { label: "Expenses", to: "/app/expenses", icon: Receipt },
      { label: "Assets", to: "/app/assets", icon: Laptop, perm: "assets:read" },
      { label: "Helpdesk", to: "/app/helpdesk", icon: LifeBuoy, perm: "helpdesk:request" },
      { label: "Approvals", to: "/app/approvals", icon: ListChecks },
    ],
  },
  {
    group: "Workspace",
    items: [
      { label: "Announcements", to: "/app/announcements", icon: Megaphone },
      { label: "Polls", to: "/app/polls", icon: Vote, perm: "polls:vote" },
      { label: "Notifications", to: "/app/notifications", icon: Bell },
      { label: "Integrations", to: "/app/integrations", icon: Plug },
      { label: "Reports", to: "/app/reports", icon: BarChart3, perm: "reports:read", feature: "reports" },
      { label: "Settings", to: "/app/settings", icon: Settings },
    ],
  },
];
