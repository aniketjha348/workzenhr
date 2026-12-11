import { ROLE_PERMISSIONS } from "./tenant-roles";

/** Platform role hierarchy. */
export const PLATFORM_ROLE_RANK: Record<string, number> = {
  SUPER_ADMIN: 3,
  OPERATIONS: 2,
  SUPPORT: 1,
};

export function platformRank(role: string | null | undefined): number {
  return role ? (PLATFORM_ROLE_RANK[role] ?? 0) : 0;
}

/** Client mirror of server PlatformActorResolver.roleSatisfies. UX only. */
export function hasPlatformRank(role: string | null | undefined, minRole: string): boolean {
  const rank = platformRank(role);
  return rank > 0 && rank >= platformRank(minRole);
}

export function resolvePermissions(role: string, customPermissions?: string[] | null): string[] {
  if (role === "OWNER" || role === "SUPER_ADMIN") return ["*"];
  if (role === "CUSTOM") {
    const perms = customPermissions ?? [];
    return ["ess:access", "announcements:read", ...perms.filter((p) => p !== "*")];
  }
  return ROLE_PERMISSIONS[role] ?? ROLE_PERMISSIONS.EMPLOYEE;
}

export function hasPerm(permissions: string[] | undefined | null, permission: string): boolean {
  if (!permissions) return false;
  return permissions.includes("*") || permissions.includes(permission);
}
