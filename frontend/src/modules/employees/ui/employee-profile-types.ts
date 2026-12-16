// Employee profile sections (V15) — DTOs for the five child collections
// under /employees/{id}/… plus the effective-dated field-history rows.
// Mirrors backend modules/employees/application/*DTO.java records; dates
// are YYYY-MM-DD strings or null.

export type ProfileSectionSegment =
  | "education"
  | "experience"
  | "skills"
  | "certifications"
  | "dependants";

export interface EducationDTO {
  id: string;
  employeeId: string;
  institution: string;
  degree: string;
  fieldOfStudy: string | null;
  startDate: string | null;
  endDate: string | null;
}

export interface ExperienceDTO {
  id: string;
  employeeId: string;
  employer: string;
  jobTitle: string;
  startDate: string | null;
  endDate: string | null;
  description: string | null;
}

export const SKILL_PROFICIENCIES = ["BEGINNER", "INTERMEDIATE", "ADVANCED", "EXPERT"] as const;
export type SkillProficiency = (typeof SKILL_PROFICIENCIES)[number];

export interface SkillDTO {
  id: string;
  employeeId: string;
  skillName: string;
  proficiency: string | null;
}

export interface CertificationDTO {
  id: string;
  employeeId: string;
  name: string;
  issuer: string | null;
  issuedDate: string | null;
  expiryDate: string | null;
}

export interface DependantDTO {
  id: string;
  employeeId: string;
  name: string;
  relation: string | null;
  dateOfBirth: string | null;
  nominee: boolean | null;
  nomineePct: number | null;
}

/** One effective-dated field change (GET /employees/{id}/history, V15). */
export interface EmployeeHistoryDTO {
  id: string;
  employeeId: string;
  fieldName: string;
  oldValue: string | null;
  newValue: string | null;
  effectiveFrom: string | null;
  changedBy: string | null;
  createdAt: string | null;
}

export const profileSectionKey = (employeeId: string, segment: ProfileSectionSegment) =>
  ["tenant", "employee", employeeId, segment] as const;

export const profileSectionUrl = (employeeId: string, segment: ProfileSectionSegment) =>
  `/api/v1/tenant/employees/${employeeId}/${segment}`;

/**
 * List payloads may arrive bare (`T[]`) or inside the backend envelope
 * (`{ data: T[] }`); accept either so the sections render in both setups.
 */
export function unwrapList<T>(payload: unknown): T[] {
  if (Array.isArray(payload)) return payload as T[];
  if (payload && typeof payload === "object") {
    const data = (payload as { data?: unknown }).data;
    if (Array.isArray(data)) return data as T[];
  }
  return [];
}
