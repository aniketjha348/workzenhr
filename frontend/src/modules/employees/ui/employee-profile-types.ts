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

/** One missing item on the profile-completeness meter (issue #108). */
export interface ProfileCompletenessItemDTO {
  key: string;
  label: string;
  /** personal | employment | education | experience | skills */
  section: string;
}

export interface ProfileCompletenessDTO {
  percent: number;
  completed: number;
  total: number;
  missing: ProfileCompletenessItemDTO[];
}

export type ProfileChangeStatus = "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";

/** One ESS profile change request (issue #108), HR decides. */
export interface ProfileChangeRequestDTO {
  id: string;
  employeeId: string;
  employeeName: string | null;
  requestedByEmail: string | null;
  changes: Record<string, string | null>;
  note: string | null;
  status: ProfileChangeStatus | string;
  decidedByEmail: string | null;
  decisionNote: string | null;
  decidedAt: string | null;
  createdAt: string | null;
}

/**
 * Fields an employee may propose changing through ESS (mirrors the backend
 * ProfileChangeField whitelist). Sensitive/statutory fields (PAN, UAN, bank)
 * and HR-owned placement fields are intentionally absent.
 */
export interface SelfServiceProfileField {
  key: string;
  label: string;
  input: "text" | "tel" | "date" | "select" | "textarea";
  maxLength?: number;
  options?: string[];
}

export const SELF_SERVICE_PROFILE_FIELDS: readonly SelfServiceProfileField[] = [
  { key: "phone", label: "Phone", input: "tel", maxLength: 20 },
  { key: "dateOfBirth", label: "Date of birth", input: "date" },
  { key: "gender", label: "Gender", input: "select", options: ["MALE", "FEMALE", "OTHER"] },
  { key: "address", label: "Address", input: "textarea", maxLength: 200 },
  { key: "city", label: "City", input: "text", maxLength: 60 },
  { key: "state", label: "State", input: "text", maxLength: 60 },
  { key: "pincode", label: "PIN code", input: "text", maxLength: 12 },
  { key: "emergencyContactName", label: "Emergency contact name", input: "text", maxLength: 80 },
  { key: "emergencyContactPhone", label: "Emergency contact phone", input: "tel", maxLength: 20 },
] as const;

/** camelCase field key -> "Field name" (frontend side of the backend whitelist). */
export function profileFieldLabel(key: string): string {
  const known = SELF_SERVICE_PROFILE_FIELDS.find((field) => field.key === key);
  if (known) return known.label;
  const spaced = key.replace(/([a-z0-9])([A-Z])/g, "$1 $2").replace(/_/g, " ");
  return spaced ? spaced.charAt(0).toUpperCase() + spaced.slice(1) : key;
}

/** Missing items grouped by section in a stable display order. */
export function groupMissingBySection(
  items: ProfileCompletenessItemDTO[],
): { section: string; items: ProfileCompletenessItemDTO[] }[] {
  const order = ["personal", "employment", "education", "experience", "skills"];
  const grouped = new Map<string, ProfileCompletenessItemDTO[]>();
  for (const item of items) {
    const bucket = grouped.get(item.section) ?? [];
    bucket.push(item);
    grouped.set(item.section, bucket);
  }
  return [...grouped.entries()]
    .sort(([a], [b]) => {
      const ai = order.indexOf(a);
      const bi = order.indexOf(b);
      return (ai === -1 ? order.length : ai) - (bi === -1 ? order.length : bi);
    })
    .map(([section, sectionItems]) => ({ section, items: sectionItems }));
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
