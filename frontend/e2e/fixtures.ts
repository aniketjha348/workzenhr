// Playwright API fixtures (#45).
//
// Deterministic backend stand-ins so browser journeys run against the real
// production build without a database. Every response is a code-backed shape
// from the app's own DTOs; mutations are recorded on `backend.calls` so tests
// assert the exact request the UI sends. Nothing here talks to the network.

import type { Page, Route } from "@playwright/test";

export type Role = "hr" | "employee" | "manager" | "platform";

export interface RecordedCall {
  method: string;
  url: string;
  body: unknown;
}

const FULL_HR_PERMISSIONS = [
  "ess:access",
  "announcements:read",
  "announcements:write",
  "employees:read",
  "employees:write",
  "employees:read_salary",
  "org:read",
  "org:write",
  "lifecycle:manage",
  "attendance:read_all",
  "attendance:write_all",
  "attendance:manage_shifts",
  "attendance:manage_holidays",
  "attendance:manage_devices",
  "attendance:approve_corrections",
  "attendance:request_wfh",
  "attendance:approve_wfh",
  "leave:read_all",
  "leave:request",
  "leave:approve",
  "leave:manage_types",
  "payroll:read_all",
  "payroll:process",
  "payroll:approve",
  "expenses:request",
  "expenses:approve",
  "expenses:read_all",
  "recruitment:read",
  "recruitment:write",
  "performance:read_all",
  "performance:write",
  "performance:manage_cycles",
  "documents:read_all",
  "documents:write",
  "assets:read",
  "assets:manage",
  "letters:request",
  "letters:manage",
  "helpdesk:request",
  "helpdesk:manage",
  "polls:vote",
  "polls:manage",
  "surveys:respond",
  "surveys:manage",
  "reports:read",
  "approvals:manage",
  "settings:manage",
  "roles:manage",
  "audit:read",
  "notifications:manage_webhooks",
];

const EMPLOYEE_PERMISSIONS = [
  "ess:access",
  "announcements:read",
  "leave:request",
  "attendance:request_wfh",
  "expenses:request",
  "letters:request",
  "helpdesk:request",
  "polls:vote",
];

const MANAGER_PERMISSIONS = [
  ...EMPLOYEE_PERMISSIONS,
  "employees:read",
  "attendance:read_all",
  "attendance:approve_corrections",
  "attendance:approve_wfh",
  "leave:read_all",
  "leave:approve",
  "expenses:approve",
  "reports:read",
];

const TENANT_INFO = {
  id: "t1",
  name: "Acme Corp",
  slug: "acme",
  logoText: null,
  brandColor: "#047f59",
  status: "ACTIVE",
  planName: "Growth",
  planKey: "growth",
  trialEndsAt: null,
  features: {
    attendance: true,
    leave: true,
    payroll: true,
    documents: true,
    recruitment: true,
    performance: true,
    reports: true,
  },
  maintenance: null,
};

const TENANT_USER = {
  id: "u1",
  name: "Aarav Sharma",
  email: "aarav@acme.test",
  role: "HR_ADMIN",
  status: "ACTIVE",
  employeeId: "e1",
  mustChangePassword: false,
};

const PLAN_MODULES = ["attendance", "leave", "payroll", "documents", "recruitment", "performance", "reports"];

export const TENANT_SESSIONS: Record<Exclude<Role, "platform">, unknown> = {
  hr: {
    userType: "tenant",
    tenant: {
      userType: "tenant",
      user: TENANT_USER,
      tenant: TENANT_INFO,
      permissions: FULL_HR_PERMISSIONS,
      planModules: PLAN_MODULES,
    },
    platform: null,
  },
  manager: {
    userType: "tenant",
    tenant: {
      userType: "tenant",
      user: { ...TENANT_USER, id: "u-mgr", name: "Meera Nair", email: "meera@acme.test", role: "DEPT_MANAGER", employeeId: "e-mgr" },
      tenant: TENANT_INFO,
      permissions: MANAGER_PERMISSIONS,
      planModules: PLAN_MODULES,
    },
    platform: null,
  },
  employee: {
    userType: "tenant",
    tenant: {
      userType: "tenant",
      user: { ...TENANT_USER, id: "u-emp", name: "Priya Verma", email: "priya@acme.test", role: "EMPLOYEE", employeeId: "e-emp" },
      tenant: TENANT_INFO,
      permissions: EMPLOYEE_PERMISSIONS,
      planModules: PLAN_MODULES,
    },
    platform: null,
  },
};

export const PLATFORM_ME = {
  userType: "platform",
  tenant: null,
  platform: {
    userType: "platform",
    user: { id: "p1", name: "Platform Ops", email: "ops@workzenhr.in", role: "SUPER_ADMIN", mustChangePassword: false },
  },
};

const OVERVIEW = {
  kpis: {
    totalEmployees: 42,
    presentToday: 31,
    absentToday: 3,
    onLeaveToday: 2,
    pendingApprovals: 4,
    openPositions: 2,
  },
  attendanceTrend: [
    { date: "2026-12-14", present: 33, absent: 2, onLeave: 1 },
    { date: "2026-12-15", present: 35, absent: 1, onLeave: 1 },
    { date: "2026-12-16", present: 32, absent: 3, onLeave: 2 },
    { date: "2026-12-17", present: 31, absent: 3, onLeave: 2 },
  ],
  deptDistribution: [
    { name: "Engineering", count: 24 },
    { name: "People Ops", count: 6 },
    { name: "Sales", count: 12 },
  ],
  upcomingBirthdays: [],
  upcomingAnniversaries: [],
  pendingLeaveRequests: [
    {
      id: "lr-1",
      employeeId: "e-emp",
      employeeName: "Priya Verma",
      leaveTypeId: "lt-casual",
      leaveTypeName: "Casual Leave",
      startDate: "2026-12-21",
      endDate: "2026-12-22",
      days: 2,
      reason: "Family function",
      status: "PENDING",
      createdAt: "2026-12-15T05:00:00Z",
    },
  ],
  recentActivities: [],
  recruitmentSnapshot: { openJobs: 2, activeCandidates: 7, interviewsThisWeek: 3 },
  whosOut: [],
  whosOutTotal: 0,
  upcomingHolidays: [],
};

const ESS_SUMMARY = {
  todayAttendance: null,
  balances: [
    { leaveTypeId: "lt-casual", leaveTypeName: "Casual Leave", year: 2026, allotted: 12, used: 3, pending: 0, available: 9 },
  ],
  myRequests: [
    {
      id: "lr-1",
      leaveTypeName: "Casual Leave",
      startDate: "2026-12-21",
      endDate: "2026-12-22",
      days: 2,
      status: "PENDING",
    },
  ],
  payslips: [
    { id: "ps-1", month: "2026-11", netPay: 52000, currency: "INR" },
  ],
  announcements: [],
  holidays: [],
  profile: {
    employeeId: "e-emp",
    name: "Priya Verma",
    employeeCode: "ACME-0042",
    designation: "Software Engineer",
    department: "Engineering",
    joiningDate: "2024-04-01",
  },
};

const MY_SCHEDULE = {
  timezone: "Asia/Kolkata",
  today: "2026-12-17",
  days: [
    {
      date: "2026-12-17",
      dayOfWeek: "THURSDAY",
      state: "SHIFT",
      shift: {
        id: "s1",
        name: "General",
        startTime: "09:00",
        endTime: "18:00",
        breakMinutes: 60,
        expectedMinutes: 540,
        shiftType: "FIXED",
        overnight: false,
        defaultShift: true,
      },
      holidayName: null,
      source: "TENANT_DEFAULT",
      shiftChanged: false,
    },
  ],
};

const WFH_POLICY = {
  enabled: true,
  maxDaysPerRequest: 5,
  maxDaysPerMonth: 10,
  minNoticeDays: 0,
  allowHalfDay: true,
  requireReason: true,
};

const WFH_REQUESTS = {
  rows: [
    {
      id: "w1",
      tenantId: "t1",
      employeeId: "e-emp",
      employeeName: "Priya Verma",
      startDate: "2026-12-21",
      endDate: "2026-12-22",
      days: 2,
      halfDay: false,
      reason: "Home internet installation",
      status: "PENDING",
      approverEmail: null,
      reviewNote: null,
      decidedAt: null,
      createdAt: "2026-12-16T05:00:00Z",
      updatedAt: "2026-12-16T05:00:00Z",
    },
  ],
  total: 1,
  page: 1,
  pageSize: 15,
};

const APPROVAL_INBOX_ROWS = [
  {
    id: "step-1",
    module: "LEAVE",
    entityType: "LEAVE_REQUEST",
    entityId: "lr-1",
    level: 1,
    createdAt: "2026-12-16T05:00:00Z",
    title: "Priya Verma · Casual Leave",
    detail: "2026-12-21 – 2026-12-22 · 2 days · Level 1",
    link: "/app/leave?request=lr-1",
  },
  {
    id: "step-2",
    module: "WFH",
    entityType: "WFH_REQUEST",
    entityId: "w1",
    level: 1,
    createdAt: "2026-12-16T06:00:00Z",
    title: "Priya Verma · Work from home",
    detail: "2026-12-21 – 2026-12-22 · 2 days · Level 1",
    link: "/app/attendance?tab=wfh&request=w1",
  },
];

export interface BackendOptions {
  role?: Role;
  /** When set, /auth/me answers as signed-in from the first paint (deep-link tests). */
  preAuthenticated?: boolean;
  /** Require a TOTP on the first /auth/login attempt. */
  requireMfa?: boolean;
  inboxRows?: unknown[];
  /** Extra exact pathname handlers (pathname -> response payload or status object). */
  overrides?: Record<string, (call: RecordedCall) => unknown>;
}

export interface Backend {
  calls: RecordedCall[];
  state: {
    me: unknown;
    requireMfa: boolean;
    unauthorized: boolean;
    signedUpSlug: string | null;
  };
  setMe: (me: unknown) => void;
  expireSession: () => void;
  mutations: () => RecordedCall[];
  lastCall: (method: string, pathPart: string) => RecordedCall | undefined;
}

function ok(route: Route, body: unknown, status = 200) {
  return route.fulfill({
    status,
    contentType: "application/json",
    body: JSON.stringify({ success: status < 400, data: body, error: null, errorCode: null }),
  });
}

function fail(route: Route, status: number, errorCode: string, message: string, details?: unknown) {
  return route.fulfill({
    status,
    contentType: "application/json",
    body: JSON.stringify({ success: false, data: null, error: message, errorCode, details }),
  });
}

export async function installBackend(page: Page, options: BackendOptions = {}): Promise<Backend> {
  const role = options.role ?? "hr";
  const calls: RecordedCall[] = [];
  const state: Backend["state"] = {
    me: options.preAuthenticated
      ? role === "platform"
        ? PLATFORM_ME
        : TENANT_SESSIONS[role]
      : { userType: "none", tenant: null, platform: null },
    requireMfa: Boolean(options.requireMfa),
    unauthorized: false,
    signedUpSlug: null,
  };

  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const method = request.method();
    const url = new URL(request.url());
    const pathname = url.pathname;
    let body: unknown = null;
    try {
      body = request.postDataJSON();
    } catch {
      body = null;
    }
    const call: RecordedCall = { method, url: `${pathname}${url.search}`, body };
    calls.push(call);

    if (state.unauthorized && method === "GET" && !pathname.startsWith("/api/v1/auth/")) {
      return fail(route, 401, "UNAUTHORIZED", "Your session has expired.");
    }
    if (method === "GET" && pathname === "/api/v1/auth/me") {
      if (state.unauthorized) {
        return fail(route, 401, "UNAUTHORIZED", "Your session has expired.");
      }
      return ok(route, state.me);
    }
    if (options.overrides?.[pathname]) {
      return ok(route, options.overrides[pathname](call));
    }

    // ---- auth ----
    if (pathname === "/api/v1/auth/workspace") {
      if (url.searchParams.get("slug") === "acme") {
        return ok(route, { name: "Acme Corp", logoText: null, brandColor: "#047f59" });
      }
      return fail(route, 404, "NOT_FOUND", "Workspace not found.");
    }
    if (pathname === "/api/v1/auth/login") {
      if (state.requireMfa) {
        const input = body as { totpCode?: string } | null;
        if (!input?.totpCode) {
          return fail(route, 401, "MFA_REQUIRED", "Enter the 6-digit code from your authenticator app.");
        }
        state.requireMfa = false;
      }
      if (role === "platform") {
        state.me = PLATFORM_ME;
        return ok(route, PLATFORM_ME.platform);
      }
      state.me = TENANT_SESSIONS[role];
      return ok(route, (state.me as { tenant: unknown }).tenant);
    }
    if (pathname === "/api/v1/auth/platform-login") {
      state.me = PLATFORM_ME;
      return ok(route, PLATFORM_ME.platform);
    }
    if (pathname === "/api/v1/auth/logout") {
      state.me = { userType: "none", tenant: null, platform: null };
      return ok(route, {});
    }
    if (pathname === "/api/v1/auth/slug-check") {
      return ok(route, { available: true });
    }
    if (pathname === "/api/v1/auth/signup") {
      state.signedUpSlug = (body as { slug?: string } | null)?.slug ?? null;
      state.me = TENANT_SESSIONS.hr;
      return ok(route, (TENANT_SESSIONS.hr as { tenant: unknown }).tenant, 201);
    }
    if (pathname === "/api/v1/auth/preferences") {
      if (method === "PUT") return ok(route, body);
      return ok(route, { preferences: {} });
    }
    if (pathname === "/api/v1/auth/mfa/status") return ok(route, { enabled: false, pending: false });
    if (pathname === "/api/v1/public/plans") {
      return ok(route, {
        rows: [
          { id: "plan-starter", key: "starter", name: "Starter", priceMonthly: 0, priceYearly: 0, isPopular: false, features: [] },
          { id: "plan-growth", key: "growth", name: "Professional", priceMonthly: 149, priceYearly: 1490, isPopular: true, features: [] },
        ],
      });
    }

    // ---- tenant workspace ----
    if (pathname === "/api/v1/tenant/overview") return ok(route, OVERVIEW);
    if (pathname === "/api/v1/tenant/onboarding") return ok(route, { items: [], done: 0, total: 0 });
    if (pathname === "/api/v1/tenant/settings") {
      return ok(route, { organization: { weeklyOffDays: [0], name: "Acme Corp" } });
    }
    if (pathname === "/api/v1/tenant/ess") return ok(route, ESS_SUMMARY);
    if (pathname === "/api/v1/tenant/documents/mine") {
      return ok(route, { documents: [], signatureRequests: [], letters: [] });
    }
    if (pathname === "/api/v1/tenant/ess/team") {
      return ok(route, {
        members: [],
        attendanceVisible: false,
        present: 0,
        absent: 0,
        onLeave: 0,
        pendingRequests: 0,
      });
    }
    if (pathname === "/api/v1/tenant/attendance/my-schedule") return ok(route, MY_SCHEDULE);
    if (pathname === "/api/v1/tenant/attendance/today-summary") {
      return ok(route, { totals: { present: 31, late: 2, absent: 3, onLeave: 2 } });
    }
    if (pathname === "/api/v1/tenant/attendance/me") {
      return ok(route, {
        month: "2026-12",
        records: [],
        summary: { present: 12, late: 1, absent: 0, onLeave: 1, halfDay: 0, holiday: 0, totalMinutes: 0, overtimeMinutes: 0 },
      });
    }
    if (pathname === "/api/v1/tenant/attendance/today") {
      return ok(route, { rows: [], total: 0, page: 1, pageSize: 15 });
    }
    if (pathname === "/api/v1/tenant/attendance/records" || pathname === "/api/v1/tenant/attendance") {
      return ok(route, { rows: [], total: 0, page: 1, pageSize: 15 });
    }
    if (pathname === "/api/v1/tenant/attendance/corrections") {
      return ok(route, { rows: [], total: 0, page: 1, pageSize: 15 });
    }
    if (pathname === "/api/v1/tenant/attendance/my-schedule") return ok(route, MY_SCHEDULE);
    if (pathname === "/api/v1/tenant/attendance/wfh/policy") {
      return ok(route, { policy: WFH_POLICY });
    }
    if (pathname === "/api/v1/tenant/attendance/wfh/requests") {
      if (method === "POST") {
        const input = body as { startDate: string; endDate: string; reason?: string };
        return ok(
          route,
          {
            request: {
              ...WFH_REQUESTS.rows[0],
              id: "w-new",
              startDate: input.startDate,
              endDate: input.endDate,
              reason: input.reason ?? null,
              status: "PENDING",
            },
          },
          201
        );
      }
      return ok(route, WFH_REQUESTS);
    }
    if (pathname.startsWith("/api/v1/tenant/attendance/wfh/requests/") && method === "PATCH") {
      const action = (body as { action?: string } | null)?.action;
      const status = action === "approve" ? "APPROVED" : action === "reject" ? "REJECTED" : "CANCELLED";
      return ok(route, {
        request: { ...WFH_REQUESTS.rows[0], status },
        pendingApproval: false,
        nextLevel: null,
      });
    }
    if (pathname === "/api/v1/tenant/attendance/shift-swaps") {
      return ok(route, { rows: [], total: 0, page: 1, pageSize: 15 });
    }
    if (pathname === "/api/v1/tenant/attendance/shifts") return ok(route, { rows: [] });
    if (pathname === "/api/v1/tenant/attendance/holidays") return ok(route, { rows: [] });
    if (pathname === "/api/v1/tenant/notifications") {
      return ok(route, { rows: [], unread: 0, total: 0, page: 1, pageSize: 20 });
    }
    if (pathname === "/api/v1/tenant/notifications/preferences") {
      return ok(route, { prefs: {}, kinds: [] });
    }
    if (pathname === "/api/v1/tenant/approvals/inbox") {
      return ok(route, { rows: options.inboxRows ?? APPROVAL_INBOX_ROWS });
    }
    if (pathname === "/api/v1/tenant/leave/types") {
      return ok(route, {
        rows: [
          { id: "lt-casual", name: "Casual Leave", code: "CL", colorKey: "sky", defaultDays: 12 },
        ],
      });
    }
    if (pathname === "/api/v1/tenant/leave/balances") {
      return ok(route, { rows: ESS_SUMMARY.balances, year: 2026 });
    }
    if (pathname === "/api/v1/tenant/leave/requests") {
      if (method === "POST") {
        return ok(route, { request: { id: "lr-new", status: "PENDING" } }, 201);
      }
      if (method === "PATCH") {
        return ok(route, { request: { id: "lr-1", status: "APPROVED" }, pendingApproval: false });
      }
      return ok(route, {
        rows: [
          {
            id: "lr-1",
            employeeId: "e-emp",
            employeeName: "Priya Verma",
            leaveTypeId: "lt-casual",
            leaveTypeName: "Casual Leave",
            startDate: "2026-12-21",
            endDate: "2026-12-22",
            days: 2,
            reason: "Family function",
            status: "PENDING",
            createdAt: "2026-12-15T05:00:00Z",
          },
        ],
        total: 1,
        page: 1,
        pageSize: 15,
      });
    }
    if (pathname === "/api/v1/tenant/leave/blackouts") return ok(route, { rows: [] });
    if (pathname === "/api/v1/tenant/leave/calendar") return ok(route, { month: "2026-12", days: [] });
    if (pathname === "/api/v1/tenant/employees" && method === "POST") {
      return ok(route, { employee: { id: "e-new" } }, 201);
    }
    if (pathname === "/api/v1/tenant/employees") {
      return ok(route, {
        rows: [
          {
            id: "e-emp",
            employeeCode: "ACME-0042",
            name: "Priya Verma",
            email: "priya@acme.test",
            departmentId: "d1",
            departmentName: "Engineering",
            designationId: "dg1",
            designationName: "Software Engineer",
            status: "ACTIVE",
            employmentType: "FULL_TIME",
            joiningDate: "2024-04-01",
          },
        ],
        total: 1,
        page: 1,
        pageSize: 15,
      });
    }
    if (pathname === "/api/v1/tenant/employees/options") {
      return ok(route, { rows: [{ id: "e-emp", name: "Priya Verma", employeeCode: "ACME-0042" }] });
    }
    if (pathname === "/api/v1/tenant/payroll/runs") {
      return ok(route, { rows: [], total: 0, page: 1, pageSize: 50 });
    }
    if (pathname === "/api/v1/tenant/payroll/payslips") {
      return ok(route, { rows: [], total: 0, page: 1, pageSize: 100 });
    }
    if (pathname === "/api/v1/tenant/payroll/rules") {
      return ok(route, { current: null, versions: [] });
    }
    if (pathname === "/api/v1/tenant/payroll/salary-templates") return ok(route, { rows: [] });
    if (pathname === "/api/v1/tenant/payroll/contractors") return ok(route, { rows: [] });
    if (pathname === "/api/v1/tenant/payroll/fbp-plans") return ok(route, { rows: [] });
    if (pathname === "/api/v1/tenant/payroll/tax-profiles") return ok(route, { rows: [] });
    if (pathname === "/api/v1/tenant/organization") {
      return ok(route, {
        departments: [{ id: "d1", name: "Engineering" }],
        designations: [{ id: "dg1", name: "Software Engineer" }],
        teams: [],
        locations: [],
      });
    }
    if (pathname === "/api/v1/tenant/audit-logs") {
      return ok(route, { rows: [], total: 0, page: 1, pageSize: 20 });
    }

    // ---- platform admin ----
    if (pathname === "/api/v1/platform/dashboard") {
      return ok(route, {
        kpis: {
          totalTenants: 12,
          activeTenants: 10,
          suspendedTenants: 1,
          trialTenants: 1,
          totalEmployees: 480,
          totalUsers: 220,
          mrr: 184000,
          monthlyRevenue: 184000,
          newThisMonth: 2,
        },
        growth: [
          { month: "2026-11", tenants: 10, employees: 420 },
          { month: "2026-12", tenants: 12, employees: 480 },
        ],
        planMix: [{ planKey: "growth", planName: "Growth", count: 12 }],
        recentTenants: [],
        recentAudit: [],
        demoRequests: { total: 0, latest: [] },
      });
    }
    if (pathname === "/api/v1/platform/tenants") {
      if (method === "POST") {
        return ok(
          route,
          {
            tenant: { id: "t-new", name: "Beta Labs", slug: "beta-labs", status: "ACTIVE", planKey: "starter" },
            tempPassword: "TempPass#1",
          },
          201
        );
      }
      return ok(route, {
        rows: [
          {
            id: "t1",
            name: "Acme Corp",
            slug: "acme",
            status: "ACTIVE",
            planKey: "growth",
            planName: "Growth",
            employeeCount: 42,
            createdAt: "2026-01-10T05:00:00Z",
          },
          {
            id: "t2",
            name: "Beta Labs",
            slug: "beta-labs",
            status: "TRIAL",
            planKey: "starter",
            planName: "Starter",
            employeeCount: 8,
            createdAt: "2026-12-01T05:00:00Z",
          },
        ],
        total: 2,
        page: 1,
        pageSize: 20,
      });
    }
    if (pathname.startsWith("/api/v1/platform/tenants/") && method === "GET") {
      return ok(route, {
        tenant: { id: "t1", name: "Acme Corp", slug: "acme", status: "ACTIVE", planKey: "growth", planName: "Growth", employeeCount: 42, createdAt: "2026-01-10T05:00:00Z" },
        users: [],
        billing: [],
        usage: { employees: 42, seats: 50 },
      });
    }
    if (pathname === "/api/v1/platform/plans") {
      return ok(route, {
        rows: [
          { id: "plan-starter", key: "starter", name: "Starter", priceMonthly: 0, priceYearly: 0, isActive: true, isPopular: false, features: [] },
          { id: "plan-growth", key: "growth", name: "Growth", priceMonthly: 149, priceYearly: 1490, isActive: true, isPopular: true, features: [] },
        ],
      });
    }
    if (pathname === "/api/v1/platform/settings") {
      return ok(route, { settings: { baseDomain: "workzenhr.in" } });
    }
    if (pathname === "/api/v1/platform/users") return ok(route, { rows: [] });

    // Default: an empty paged list keeps most screens stable.
    if (method === "GET") {
      return ok(route, { rows: [], total: 0, page: 1, pageSize: 20 });
    }
    return ok(route, {});
  });

  return {
    calls,
    state,
    setMe: (me) => {
      state.me = me;
    },
    expireSession: () => {
      state.unauthorized = true;
    },
    mutations: () => calls.filter((c) => c.method !== "GET"),
    lastCall: (method, pathPart) => [...calls].reverse().find((c) => c.method === method && c.url.includes(pathPart)),
  };
}

/** Freeze the browser clock so relative timestamps and snapshots are deterministic. */
export async function freezeClock(page: Page) {
  await page.clock.install({ time: new Date("2026-12-17T09:30:00Z") });
}
