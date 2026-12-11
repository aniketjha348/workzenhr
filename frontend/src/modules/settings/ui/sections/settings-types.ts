// Shared types for the settings sections — moved verbatim from
// `SettingsPage.tsx` so the entry page and its section components share one
// definition without duplicating shapes.
import type { TenantUserDTO } from "@/modules/platform-admin/types";
import type { TenantSettingsDTO } from "../../types";

// The settings service returns the tenant's tax-declaration lock day-month
// alongside the organization DTO; the shared DTO type predates the column.
export type OrganizationWithLock = TenantSettingsDTO["organization"] & { taxDeclarationLockDayMonth?: string | null };

export interface OrganizationForm {
  name: string;
  industry: string;
  companySize: string;
  about: string;
  logoText: string;
  brandColor: string;
  timezone: string;
  leaveYearType: string;
  leaveYearStartMonth: number;
  allowCrossYearLeave: boolean;
  taxDeclarationLockDayMonth: string;
}

export interface RolesPayload {
  defaults: { role: string; label: string; permissions: string[] }[];
  custom: { id: string; name: string; description: string | null; permissions: string[] }[];
  members: TenantUserDTO[];
}
