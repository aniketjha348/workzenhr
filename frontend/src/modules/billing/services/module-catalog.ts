// WorkZen HR — central module catalog (plan entitlements).
//
// One source of truth for module keys, labels and categories. Modules mirror
// the actually implemented workspace surfaces (tenant sidebar destinations) and
// the feature flags that already gate some of them. The catalog is code; which
// modules a plan includes is data (Plan.modules).

export const MODULE_CATEGORIES = [
  "Overview",
  "People",
  "Time",
  "Finance",
  "Talent",
  "Workplace",
  "Insights",
  "Configure",
] as const;
export type ModuleCategory = (typeof MODULE_CATEGORIES)[number];

export interface ModuleDefinition {
  key: string;
  label: string;
  description: string;
  category: ModuleCategory;
  /** Existing sidebar/API feature-flag key when this module is gated. */
  featureFlag?: string;
  /** Lucide icon name for the future platform-admin checkbox UI. */
  icon?: string;
}

export const MODULE_CATALOG: ModuleDefinition[] = [
  { key: "dashboard", label: "Dashboard", description: "Workforce KPIs, trends and quick actions.", category: "Overview", icon: "LayoutDashboard" },
  { key: "ess", label: "My Workspace", description: "Employee self-service: attendance, leave, payslips and announcements.", category: "Overview", icon: "UserRound" },
  { key: "employees", label: "Employees", description: "Employee directory, profiles, documents and lifecycle records.", category: "People", icon: "Users" },
  { key: "lifecycle", label: "Onboarding & Exit", description: "Onboarding checklists, probation, exits and full & final settlement.", category: "People", icon: "ClipboardCheck" },
  { key: "organization", label: "Organization", description: "Departments, designations, teams, locations and org chart.", category: "People", icon: "Network" },
  { key: "attendance", label: "Attendance", description: "Check-in/out, shifts, holidays, corrections and registers.", category: "Time", featureFlag: "attendance", icon: "Clock" },
  { key: "leave", label: "Leave", description: "Leave types, balances, requests and approval chains.", category: "Time", featureFlag: "leave", icon: "CalendarDays" },
  { key: "payroll", label: "Payroll", description: "Salary structures, payroll runs, payslips and statutory rules.", category: "Finance", featureFlag: "payroll", icon: "Wallet" },
  { key: "expenses", label: "Expenses", description: "Expense claims, approvals and reimbursement tracking.", category: "Finance", icon: "Receipt" },
  { key: "recruitment", label: "Recruitment", description: "Job openings, candidate pipeline, interviews and analytics.", category: "Talent", featureFlag: "recruitment", icon: "UserPlus" },
  { key: "performance", label: "Performance", description: "Review cycles, ratings, goals and acknowledgements.", category: "Talent", featureFlag: "performance", icon: "Target" },
  { key: "announcements", label: "Announcements", description: "Company announcements with pinning and acknowledgements.", category: "Workplace", icon: "Megaphone" },
  { key: "documents", label: "Documents", description: "Secure employee documents, visibility levels and access logs.", category: "Workplace", featureFlag: "documents", icon: "FolderLock" },
  { key: "assets", label: "Assets", description: "Asset register, allocation, returns and history.", category: "Workplace", icon: "Laptop" },
  { key: "letters", label: "Letters", description: "HR letter templates, requests and issuance.", category: "Workplace", icon: "FileText" },
  { key: "helpdesk", label: "Helpdesk", description: "Employee support tickets and resolution workflow.", category: "Workplace", icon: "LifeBuoy" },
  { key: "polls", label: "Polls", description: "Engagement polls with live results.", category: "Workplace", icon: "Vote" },
  { key: "surveys", label: "Surveys & eNPS", description: "Structured engagement surveys with anonymity thresholds and aggregate results.", category: "Workplace", icon: "ClipboardList" },
  { key: "notifications", label: "Notifications", description: "In-app notification inbox and per-kind preferences.", category: "Workplace", icon: "Bell" },
  { key: "approvals", label: "Approvals", description: "Multi-level approval workflows and the approver inbox.", category: "Configure", icon: "ListChecks" },
  { key: "reports", label: "Reports", description: "Headcount, attendance, leave, payroll, attrition and hiring reports.", category: "Insights", featureFlag: "reports", icon: "BarChart3" },
  { key: "settings", label: "Settings", description: "Organization profile, statutory identity, roles and audit log.", category: "Configure", icon: "Settings" },
];

export const MODULE_KEYS: string[] = MODULE_CATALOG.map((m) => m.key);
const MODULE_BY_KEY = new Map(MODULE_CATALOG.map((m) => [m.key, m]));

export const MODULE_KEY_PATTERN = /^[a-z][a-z0-9_]*$/;

export function getModule(key: string): ModuleDefinition | undefined {
  return MODULE_BY_KEY.get(key);
}

/** Modules that the sidebar never gated by plan (available on every plan). */
export const ALWAYS_ON_MODULES: string[] = MODULE_CATALOG.filter((m) => !m.featureFlag).map((m) => m.key);

/** Modules that already had a plan gate (the old hardcoded PLAN_MODULES). */
export const LEGACY_FEATURE_MODULES: string[] = MODULE_CATALOG.filter((m) => m.featureFlag).map((m) => m.key);

/** Exactly the old PLAN_MODULES behaviour (feature-gated keys only). */
export function legacyFeatureModulesForPlan(planKey: string | null | undefined): string[] {
  if (planKey === "starter") return ["attendance", "leave"];
  // Unknown plans keep full access: never silently lose a customer's modules.
  return [...LEGACY_FEATURE_MODULES];
}

/** Full module set a plan should be backfilled with (always-on + gated). */
export function modulesForPlanKey(planKey: string | null | undefined): string[] {
  return [...ALWAYS_ON_MODULES, ...legacyFeatureModulesForPlan(planKey)];
}

export function validateModuleKeys(keys: readonly string[]): {
  valid: string[];
  invalid: string[];
  duplicates: string[];
} {
  const seen = new Set<string>();
  const valid: string[] = [];
  const invalid: string[] = [];
  const duplicates: string[] = [];
  for (const key of keys) {
    if (!MODULE_BY_KEY.has(key)) invalid.push(key);
    else if (seen.has(key)) duplicates.push(key);
    else {
      seen.add(key);
      valid.push(key);
    }
  }
  return { valid, invalid, duplicates };
}

/**
 * Parse the stored Plan.modules value.
 *   null / malformed -> initialized: false (fallback applies, never "empty")
 *   "[]"             -> initialized: true, modules: [] (intentionally empty)
 */
export function parsePlanModules(value: string | null | undefined): {
  initialized: boolean;
  modules: string[];
  invalid: string[];
} {
  if (value === null || value === undefined) return { initialized: false, modules: [], invalid: [] };
  try {
    const parsed: unknown = JSON.parse(value);
    if (!Array.isArray(parsed) || parsed.some((v) => typeof v !== "string")) {
      return { initialized: false, modules: [], invalid: [] };
    }
    const { valid, invalid } = validateModuleKeys(parsed);
    return { initialized: true, modules: valid, invalid };
  } catch {
    return { initialized: false, modules: [], invalid: [] };
  }
}

/**
 * Map a request path to the plan-gated module it needs, or null when the
 * path is not plan-gated (always-on modules, auth, platform, search…).
 * Only feature-flagged modules (LEGACY_FEATURE_MODULES) are gated — the
 * same set the sidebar historically gated by plan.
 */
export function gatedModuleFromPath(pathname: string): string | null {
  const segments = pathname.split("/").filter(Boolean);
  const tenantIdx = segments.indexOf("tenant");
  if (tenantIdx === -1) return null;
  const seg = segments[tenantIdx + 1] ?? "";
  return LEGACY_FEATURE_MODULES.includes(seg) ? seg : null;
}

/**
 * Resolve a subscription's entitled modules (Phase 7 grandfathering):
 * latest snapshot wins when initialized; otherwise the plan's stored
 * modules when initialized; otherwise the legacy per-plan mapping.
 * Always-on modules are unioned in at every level so a snapshot can
 * never strip core surfaces. Malformed stored JSON falls back a level
 * instead of emptying entitlement.
 */
export function resolveEntitledModules(
  snapshotModules: string | null | undefined,
  planModules: string | null | undefined,
  planKey: string | null | undefined,
): string[] {
  const snap = parsePlanModules(snapshotModules);
  if (snap.initialized) return [...new Set([...ALWAYS_ON_MODULES, ...snap.modules])];
  const plan = parsePlanModules(planModules);
  if (plan.initialized) return [...new Set([...ALWAYS_ON_MODULES, ...plan.modules])];
  return modulesForPlanKey(planKey);
}
