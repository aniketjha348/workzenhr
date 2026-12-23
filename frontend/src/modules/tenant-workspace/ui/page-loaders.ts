"use client";

// WorkZen HR — per-view chunk loaders + sidebar intent preload.
//
// TenantApp lazy-loads every workspace page so the initial bundle is the
// shell. This module owns those loader specifiers so the SAME memoized promise
// is shared by `React.lazy()` and by hover/focus intent on the sidebar: the
// chunk starts downloading before the click, and the click (via React.lazy)
// reuses the in-flight promise instead of firing a second import.
//
// Kept separate from TenantApp so TenantApp only imports what it renders and
// callers (sidebar / command palette / tests) can warm a route without pulling
// the shell component graph into their module.

function memoized<T>(factory: () => Promise<T>): () => Promise<T> {
  let pending: Promise<T> | null = null;
  return () => {
    if (!pending) {
      pending = factory().catch((error: unknown) => {
        // A rejected load must not be cached: the next intent, or the real
        // navigation (whose React.lazy factory has not run yet), retries.
        pending = null;
        throw error;
      });
    }
    return pending;
  };
}

export const PAGE_LOADERS = {
  dashboard: memoized(() => import("@/modules/reports/ui/DashboardPage")),
  ess: memoized(() => import("@/modules/employees/ui/EssPage")),
  employees: memoized(() => import("@/modules/employees/ui/EmployeesPage")),
  idCards: memoized(() => import("@/modules/employees/ui/IdCardsPage")),
  employeeDetail: memoized(() => import("@/modules/employees/ui/EmployeeDetailPage")),
  organization: memoized(() => import("@/modules/employees/ui/OrganizationPage")),
  attendance: memoized(() => import("@/modules/attendance/ui/AttendancePage")),
  leave: memoized(() => import("@/modules/leave/ui/LeavePage")),
  payroll: memoized(() => import("@/modules/payroll/ui/PayrollPage")),
  recruitment: memoized(() => import("@/modules/recruitment/ui/RecruitmentPage")),
  performance: memoized(() => import("@/modules/performance/ui/PerformancePage")),
  feed: memoized(() => import("@/modules/communications/ui/FeedPage")),
  announcements: memoized(() => import("@/modules/communications/ui/AnnouncementsPage")),
  documents: memoized(() => import("@/modules/documents/ui/DocumentsPage")),
  reports: memoized(() => import("@/modules/reports/ui/ReportsPage")),
  settings: memoized(() => import("@/modules/settings/ui/SettingsPage")),
  billing: memoized(() => import("@/modules/billing/ui/TenantBillingPage")),
  account: memoized(() => import("@/modules/tenant-workspace/ui/account/AccountPage")),
  integrations: memoized(() => import("@/modules/tenant-workspace/ui/integrations/IntegrationsPage")),
  lifecycle: memoized(() => import("@/modules/lifecycle/ui/LifecyclePage")),
  assets: memoized(() => import("@/modules/assets/ui/AssetsPage")),
  expenses: memoized(() => import("@/modules/expenses/ui/ExpensesPage")),
  letters: memoized(() => import("@/modules/documents/ui/letters/LettersPage")),
  helpdesk: memoized(() => import("@/modules/communications/ui/HelpdeskPage")),
  polls: memoized(() => import("@/modules/communications/ui/PollsPage")),
  surveys: memoized(() => import("@/modules/communications/ui/SurveysPage")),
  notifications: memoized(() => import("@/modules/notifications/ui/NotificationsPage")),
  inbox: memoized(() => import("@/modules/notifications/ui/InboxPage")),
  approvals: memoized(() => import("@/modules/approvals/ui/ApprovalsPage")),
  uiKit: memoized(() => import("@/modules/tenant-workspace/ui/UiKitPage")),
} as const;

export type PageLoaderKey = keyof typeof PAGE_LOADERS;

/** Route section (second segment, e.g. "employees") -> loader key. */
const SECTION_LOADERS: Record<string, PageLoaderKey> = {
  dashboard: "dashboard",
  ess: "ess",
  employees: "employees",
  "id-cards": "idCards",
  organization: "organization",
  attendance: "attendance",
  leave: "leave",
  payroll: "payroll",
  recruitment: "recruitment",
  performance: "performance",
  feed: "feed",
  announcements: "announcements",
  documents: "documents",
  reports: "reports",
  settings: "settings",
  billing: "billing",
  account: "account",
  integrations: "integrations",
  lifecycle: "lifecycle",
  assets: "assets",
  expenses: "expenses",
  letters: "letters",
  helpdesk: "helpdesk",
  polls: "polls",
  surveys: "surveys",
  notifications: "notifications",
  inbox: "inbox",
  approvals: "approvals",
  "ui-kit": "uiKit",
};

/**
 * Resolve the loader key for an internal workspace path.
 * `/app/employees` -> "employees"; `/app/employees/:id` -> "employeeDetail".
 */
export function pageKeyForPath(path: string): PageLoaderKey | null {
  const segments = path.replace(/^\//, "").split("/").filter(Boolean); // ['app', section, param]
  const section = segments[1] ?? "";
  if (section === "employees" && segments[2]) return "employeeDetail";
  return SECTION_LOADERS[section] ?? null;
}

/** Warm the chunk for a workspace path. Fire-and-forget, never throws. */
export function preloadPage(path: string): void {
  const key = pageKeyForPath(path);
  if (!key) return;
  void PAGE_LOADERS[key]().catch(() => undefined);
}
