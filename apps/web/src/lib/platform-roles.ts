// ---------------------------------------------------------------------------
// Platform (staff) roles and the read gates that go with them.
//
// The console has three staff roles and they were never differentiated on reads:
// a SUPPORT agent could open Payments, the MRR dashboard, the platform staff
// directory and the global kill switches. Writes were already gated, so this
// module mirrors the write matrix for reads.
//
//   SUPER_ADMIN  everything
//   FINANCE      billing, payments, subscriptions, MRR, organizations
//   SUPPORT      organizations, demo leads, audit trail, health
// ---------------------------------------------------------------------------

export const PLATFORM_ROLES = ["SUPER_ADMIN", "SUPPORT", "FINANCE"] as const
export type PlatformRole = (typeof PLATFORM_ROLES)[number]

/** Staff-account and global-configuration surfaces. */
export const PLATFORM_ADMIN_ROLES: readonly string[] = ["SUPER_ADMIN"]

/** Money: payments, subscriptions, MRR / revenue dashboards. */
export const PLATFORM_FINANCE_ROLES: readonly string[] = ["SUPER_ADMIN", "FINANCE"]

/** Customer-facing support surfaces (organizations, leads, audit trail). */
export const PLATFORM_SUPPORT_ROLES: readonly string[] = ["SUPER_ADMIN", "FINANCE", "SUPPORT"]

/** Which console sections each role may open — drives the sidebar. */
export const PLATFORM_NAV_ACCESS: Record<string, readonly PlatformRole[]> = {
  dashboard: ["SUPER_ADMIN", "FINANCE"],
  tenants: ["SUPER_ADMIN", "FINANCE", "SUPPORT"],
  leads: ["SUPER_ADMIN", "FINANCE", "SUPPORT"],
  subscriptions: ["SUPER_ADMIN", "FINANCE"],
  payments: ["SUPER_ADMIN", "FINANCE"],
  plans: ["SUPER_ADMIN", "FINANCE", "SUPPORT"],
  users: ["SUPER_ADMIN"],
  audit: ["SUPER_ADMIN", "FINANCE", "SUPPORT"],
  settings: ["SUPER_ADMIN"],
  monitoring: ["SUPER_ADMIN", "FINANCE", "SUPPORT"],
}

export function canOpenPlatformPage(role: string | null | undefined, pageKey: string): boolean {
  if (!role) return false
  const allowed = PLATFORM_NAV_ACCESS[pageKey]
  return allowed ? allowed.includes(role as PlatformRole) : true
}
