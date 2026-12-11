// Recruitment module DTOs (split from `@/lib/types` per plan §6 — the
// `Recruitment` section moves here verbatim; `@/lib/types` is not edited in
// this wave and its copies are deleted when the types split lands in W23).
// `RecruitmentAnalytics` was the page-local interface in
// `tenant/pages/recruitment.tsx` — moved here verbatim.

export interface JobOpeningDTO {
  id: string;
  title: string;
  departmentId: string | null;
  departmentName?: string | null;
  location: string | null;
  employmentType: string;
  workMode: string;
  openings: number;
  minSalary: number | null;
  maxSalary: number | null;
  description: string | null;
  status: string;
  postedAt: string;
  candidateCounts?: Record<string, number>;
  totalCandidates?: number;
}

export interface CandidateDTO {
  id: string;
  jobOpeningId: string;
  jobTitle: string;
  name: string;
  email: string;
  phone: string | null;
  source: string | null;
  stage: string;
  rating: number | null;
  summary: string | null;
  notes: string | null;
  appliedAt: string;
  updatedAt: string;
}

export interface InterviewDTO {
  id: string;
  candidateId: string;
  candidateName: string;
  jobTitle: string;
  round: string;
  scheduledAt: string;
  mode: string;
  interviewer: string;
  locationOrLink: string | null;
  feedback: string | null;
  rating: number | null;
  outcome: string | null;
}

export interface RecruitmentAnalytics {
  funnel: { stage: string; count: number }[];
  openJobs: number;
  activeCandidates: number;
  interviewsThisWeek: number;
  offersOutstanding: number;
  hiresThisQuarter: number;
  avgTimeToHireDays: number;
  byDepartment: { name: string; count: number }[];
}
