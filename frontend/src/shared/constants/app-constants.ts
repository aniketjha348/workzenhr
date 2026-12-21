// WorkZen HR — shared client-safe constants (roles, slug rules, status
// enums). Split from src/lib/constants.ts in W23 (plan §13.4); the app
// identity constants (APP_NAME…) live in @/config/app.

export const TENANT_ROLES = [
  { key: "OWNER", label: "Organization Owner" },
  { key: "HR_ADMIN", label: "HR Admin" },
  { key: "HR_MANAGER", label: "HR Manager" },
  { key: "DEPT_MANAGER", label: "Department Manager" },
  { key: "TEAM_LEAD", label: "Team Lead" },
  { key: "PAYROLL_ADMIN", label: "Payroll Administrator" },
  { key: "RECRUITER", label: "Recruiter" },
  { key: "EMPLOYEE", label: "Employee" },
] as const;

export const PLATFORM_ROLES = [
  { key: "SUPER_ADMIN", label: "Super Admin" },
  { key: "OPERATIONS", label: "Operations" },
  { key: "SUPPORT", label: "Support" },
] as const;

export const ROLE_LABELS: Record<string, string> = {
  ...Object.fromEntries(TENANT_ROLES.map((r) => [r.key, r.label])),
  ...Object.fromEntries(PLATFORM_ROLES.map((r) => [r.key, r.label])),
  CUSTOM: "Custom Role",
};

export const SLUG_REGEX = /^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$/;

export const RESERVED_SLUGS = [
  "www", "admin", "api", "app", "platform", "mail", "smtp", "ftp",
  "static", "assets", "cdn", "support", "help", "login", "signup",
  "dashboard", "meridian", "workzen", "workzenhr", "blog", "docs", "status", "billing",
];

export const EMPLOYMENT_STATUSES = ["PROBATION", "ACTIVE", "NOTICE_PERIOD", "EXITED"] as const;
export const EMPLOYMENT_TYPES = ["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"] as const;
export const LEAVE_STATUSES = ["PENDING", "APPROVED", "REJECTED", "CANCELLED"] as const;
export const ATTENDANCE_STATUSES = ["PRESENT", "LATE", "ABSENT", "ON_LEAVE", "HALF_DAY", "HOLIDAY"] as const;
export const RECRUITMENT_STAGES = ["APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"] as const;
export const DOCUMENT_CATEGORIES = ["OFFER_LETTER", "CONTRACT", "CERTIFICATE", "POLICY", "ID_PROOF", "OTHER"] as const;
export const PAYROLL_RUN_STATUSES = ["DRAFT", "PENDING_APPROVAL", "APPROVED", "PAID", "LOCKED", "REVERSED", "CANCELLED"] as const;
export const SUBSCRIPTION_STATUSES = ["TRIAL", "ACTIVE", "PAST_DUE", "CANCELLED"] as const;
export const PAYMENT_STATUSES = ["PAID", "PENDING", "FAILED", "REFUNDED"] as const;
export const TENANT_STATUSES = ["ACTIVE", "SUSPENDED", "DELETED"] as const;

export const DEFAULT_BRAND_COLORS = [
  "#3b82f6", "#0d9488", "#ca8a04", "#dc2626", "#7c3aed", "#334155",
] as const;
