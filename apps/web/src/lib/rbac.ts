// ---------------------------------------------------------------------------
// RBAC — granular permission matrix. The API layer enforces permissions;
// the UI merely hides what the user cannot do (defense in depth).
// ---------------------------------------------------------------------------

export const PERMISSIONS = [
  "dashboard:view",
  "employees:read", "employees:write", "employees:delete",
  "org:read", "org:manage",
  "attendance:read", "attendance:write",
  "leave:read", "leave:manage", "leave:request", "leave:approve",
  "payroll:read", "payroll:self:read", "payroll:manage", "payroll:approve",
  "recruitment:read", "recruitment:manage",
  "performance:read", "performance:manage",
  "announcements:read", "announcements:manage",
  "documents:read", "documents:manage",
  "reports:read",
  "team:manage",
  "settings:manage",
  "audit:read",
] as const

export type Permission = (typeof PERMISSIONS)[number]
export type Role = "OWNER" | "HR_ADMIN" | "HR_MANAGER" | "DEPT_MANAGER" | "TEAM_LEAD" | "PAYROLL_ADMIN" | "RECRUITER" | "EMPLOYEE"

const MATRIX: Record<Role, Permission[]> = {
  OWNER: [...PERMISSIONS],
  HR_ADMIN: [
    "dashboard:view", "employees:read", "employees:write", "employees:delete", "org:read", "org:manage",
    "attendance:read", "attendance:write", "leave:read", "leave:manage", "leave:approve",
    "payroll:read", "payroll:self:read",
    "recruitment:read", "recruitment:manage", "performance:read", "performance:manage",
    "announcements:read", "announcements:manage", "documents:read", "documents:manage",
    "reports:read", "team:manage", "settings:manage", "audit:read",
  ],
  HR_MANAGER: [
    "dashboard:view", "employees:read", "employees:write", "org:read",
    "attendance:read", "attendance:write", "leave:read", "leave:manage", "leave:request", "leave:approve",
    "payroll:self:read",
    "recruitment:read", "recruitment:manage", "performance:read", "performance:manage",
    "announcements:read", "announcements:manage", "documents:read", "documents:manage", "reports:read",
  ],
  DEPT_MANAGER: [
    "dashboard:view", "employees:read", "org:read", "attendance:read", "attendance:write",
    "leave:read", "leave:request", "leave:approve", "performance:read", "performance:manage", "payroll:self:read",
    "announcements:read", "documents:read", "reports:read",
  ],
  TEAM_LEAD: [
    "dashboard:view", "employees:read", "org:read", "attendance:read", "attendance:write",
    "leave:read", "leave:request", "leave:approve", "performance:read", "announcements:read", "documents:read", "payroll:self:read",
  ],
  PAYROLL_ADMIN: [
    "dashboard:view", "employees:read", "org:read", "attendance:read",
    "leave:read", "leave:request",
    "payroll:read", "payroll:self:read", "payroll:manage", "reports:read", "audit:read",
  ],
  RECRUITER: [
    "dashboard:view", "employees:read", "org:read",
    "leave:read", "leave:request", "payroll:self:read",
    "recruitment:read", "recruitment:manage", "announcements:read", "documents:read",
  ],
  EMPLOYEE: [
    "dashboard:view", "attendance:read", "leave:read", "leave:request",
    "payroll:self:read", "performance:read", "announcements:read", "documents:read", "org:read",
  ],
}

export function can(role: string, perm: Permission): boolean {
  return (MATRIX[role as Role] || []).includes(perm)
}

export function canAny(role: string, perms: Permission[]): boolean {
  return perms.some((p) => can(role, p))
}

export function permissionsFor(role: string): Permission[] {
  return MATRIX[role as Role] || []
}

export const ROLE_LABELS: Record<Role, string> = {
  OWNER: "Organization Owner",
  HR_ADMIN: "HR Admin",
  HR_MANAGER: "HR Manager",
  DEPT_MANAGER: "Department Manager",
  TEAM_LEAD: "Team Lead",
  PAYROLL_ADMIN: "Payroll Administrator",
  RECRUITER: "Recruiter",
  EMPLOYEE: "Employee",
}
