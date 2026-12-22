// Platform-admin module DTOs (split from `@/lib/types` per plan §6 — the
// platform section's tenant/user/audit DTOs move here verbatim; `@/lib/types`
// is not edited in this wave and its copies are deleted when the types split
// lands in W23). Plan/Subscription/Payment DTOs are NOT copied here yet:
// billing (W18, concurrent) owns them and tenant-detail keeps importing
// them via `@/lib/types` mid-flight (task instruction for this wave).

export interface TenantDTO {
  id: string;
  name: string;
  slug: string;
  status: string;
  ownerName: string;
  ownerEmail: string;
  industry: string | null;
  companySize: string | null;
  logoText: string | null;
  brandColor: string;
  customDomain: string | null;
  about: string | null;
  domainVerified: boolean;
  createdAt: string;
  suspendedAt: string | null;
  deletedAt: string | null;
  employeeCount?: number;
  planName?: string;
  planKey?: string;
  subscriptionStatus?: string;
  currentPeriodEnd?: string | null;
}

export interface PlatformUserDTO {
  id: string;
  name: string;
  email: string;
  role: string;
  status: string;
  lastLoginAt: string | null;
  createdAt: string;
}

export interface AuditLogDTO {
  id: string;
  actorEmail: string;
  actorRole?: string | null;
  action: string;
  entityType: string | null;
  entityId: string | null;
  summary: string;
  createdAt: string;
}

export interface TenantUserDTO {
  id: string;
  email: string;
  role: string;
  customRoleId: string | null;
  customRoleName?: string | null;
  status: string;
  lastLoginAt: string | null;
  employeeId: string | null;
  employeeName?: string | null;
  createdAt: string;
}
