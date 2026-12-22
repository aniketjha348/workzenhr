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
  MessageSquare, Palette, IdCard,
} from "lucide-react";

export interface NavItem {
  label: string;
  to: string;
  icon?: typeof Users;
  perm?: string;
  feature?: string;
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
          { label: "Self Service", to: "/app/ess" },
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
      { label: "Announcements", to: "/app/announcements", icon: Megaphone },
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
          { label: "Work from Home", to: "/app/attendance?tab=wfh" },
          { label: "Corrections", to: "/app/attendance?tab=corrections" },
          { label: "Shift Swaps", to: "/app/attendance?tab=shift-swaps" },
          { label: "Shifts", to: "/app/attendance?tab=shifts", perm: "shifts:manage" },
          { label: "Holidays", to: "/app/attendance?tab=holidays", perm: "holidays:manage" },
          { label: "Biometric", to: "/app/attendance?tab=biometric", perm: "biometric:manage" },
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
          { label: "Payroll Runs", to: "/app/payroll?tab=runs" },
          { label: "My Payslips", to: "/app/payroll?tab=mine" },
          { label: "Salary Structures", to: "/app/payroll?tab=structures" },
          { label: "TDS & Tax", to: "/app/payroll?tab=tds" },
          { label: "Loans & Advances", to: "/app/payroll?tab=loans" },
          { label: "Contractors", to: "/app/payroll?tab=contractors" },
        ],
      },
      { label: "Expenses", to: "/app/expenses", icon: Receipt },
      { label: "Approvals", to: "/app/approvals", icon: ListChecks },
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
      { label: "Letters", to: "/app/letters", icon: FileText },
      { label: "Assets", to: "/app/assets", icon: Laptop, perm: "assets:read" },
      { label: "Helpdesk", to: "/app/helpdesk", icon: LifeBuoy, perm: "helpdesk:request" },
    ],
  },
  {
    group: "Admin",
    items: [
      { label: "Integrations", to: "/app/integrations", icon: Plug },
      {
        label: "Settings",
        to: "/app/settings",
        icon: Settings,
        children: [
          { label: "Organization", to: "/app/settings?tab=organization" },
          { label: "Roles & Permissions", to: "/app/settings?tab=roles" },
          { label: "Audit Log", to: "/app/settings?tab=audit" },
        ],
      },
      { label: "UI Kit", to: "/app/ui-kit", icon: Palette },
    ],
  },
];
