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
  MessageSquare, Palette,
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
      { label: "Notifications", to: "/app/notifications", icon: Bell },
    ],
  },
  {
    group: "People & Culture",
    items: [
      { label: "Employees", to: "/app/employees", icon: Users, perm: "employees:read" },
      { label: "Onboarding & Exit", to: "/app/lifecycle", icon: ClipboardCheck, perm: "lifecycle:manage" },
      { label: "Organization", to: "/app/organization", icon: Network, perm: "org:read" },
      { label: "Team feed", to: "/app/feed", icon: MessageSquare, perm: "announcements:read" },
      { label: "Announcements", to: "/app/announcements", icon: Megaphone },
      { label: "Polls", to: "/app/polls", icon: Vote, perm: "polls:vote" },
      { label: "Surveys", to: "/app/surveys", icon: ClipboardList, perm: "surveys:respond" },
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
      { label: "Approvals", to: "/app/approvals", icon: ListChecks },
      { label: "Reports", to: "/app/reports", icon: BarChart3, perm: "reports:read", feature: "reports" },
    ],
  },
  {
    group: "Workplace",
    items: [
      { label: "Documents", to: "/app/documents", icon: FolderLock, feature: "documents" },
      { label: "Letters", to: "/app/letters", icon: FileText },
      { label: "Assets", to: "/app/assets", icon: Laptop, perm: "assets:read" },
      { label: "Helpdesk", to: "/app/helpdesk", icon: LifeBuoy, perm: "helpdesk:request" },
    ],
  },
  {
    group: "Admin",
    items: [
      { label: "Integrations", to: "/app/integrations", icon: Plug },
      { label: "Settings", to: "/app/settings", icon: Settings },
      { label: "UI Kit", to: "/app/ui-kit", icon: Palette },
    ],
  },
];
