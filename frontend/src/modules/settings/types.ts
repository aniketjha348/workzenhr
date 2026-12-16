// Settings module DTOs (Wave 21, plan §5.10/§13.2).
//
// `TenantOrganizationDTO` / `TenantSettingsDTO` are the shapes formerly
// defined locally in the settings page (`SettingsPayload`), moved verbatim
// so the page and the tenant-settings service share one definition.
// `StatutoryProfileDTO` is NOT redefined here: per plan §4/§6 (W13) it is a
// payroll DTO homed in `@/modules/payroll/types` — settings imports the
// type from there and duplicates nothing. `@/lib/types` is not edited in
// this wave (its copies are deleted when the types split lands in W23).
import type { StatutoryProfileDTO } from "@/modules/payroll/types";

export type { StatutoryProfileDTO };

export interface TenantOrganizationDTO {
  id: string;
  name: string;
  slug: string;
  industry: string | null;
  companySize: string | null;
  about: string | null;
  logoText: string | null;
  brandColor: string;
  weeklyOffDays: number[];
  /** IANA zone used for every business date (attendance day boundary,
   *  leave years, payroll cut-off, scheduled jobs). */
  timezone: string;
  /** Leave-year policy: CALENDAR | FINANCIAL | CUSTOM (+ start month). */
  leaveYearType: string;
  leaveYearStartMonth: number;
  allowCrossYearLeave: boolean;
  status: string;
  createdAt: string;
}

export interface TenantSettingsDTO {
  organization: TenantOrganizationDTO;
  features: Record<string, boolean>;
  maintenance: { enabled: boolean; message: string } | null;
  statutory: StatutoryProfileDTO | null;
}
