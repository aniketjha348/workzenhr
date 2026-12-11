// Recruitment — shared constants extracted from RecruitmentPage.tsx:
// pipeline stages, work/employment/interview option lists and candidate
// source options. Pure module (no hooks/browser deps).
export const STAGES = ["APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"] as const;
export const WORK_MODES = ["ONSITE", "HYBRID", "REMOTE"] as const;
export const EMPLOYMENT_TYPES = ["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"] as const;
export const INTERVIEW_MODES = ["VIDEO", "ONSITE", "PHONE"] as const;
export const INTERVIEW_OUTCOMES = ["PENDING", "ADVANCED", "REJECTED", "OFFER"] as const;
export const SOURCE_OPTIONS = [
  { value: "careers_page", label: "Careers page" },
  { value: "linkedin", label: "LinkedIn" },
  { value: "referral", label: "Referral" },
  { value: "agency", label: "Agency" },
  { value: "other", label: "Other" },
];
