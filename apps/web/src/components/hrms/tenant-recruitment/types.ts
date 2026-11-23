// Shared types and stages for the recruitment modules.
export const STAGES = ["APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"] as const

export interface JobRow {
  id: string; title: string; location: string | null; employmentType: string; openings: number
  minSalary: number | null; maxSalary: number | null; status: string; description: string | null
  department: { name: string } | null; hiringManager: { firstName: string; lastName: string } | null
  _count: { applications: number }
}
export interface AppRow {
  id: string; stage: string; rating: number | null; notes: string | null; appliedAt: string; updatedAt: string
  candidate: { id: string; firstName: string; lastName: string; email: string; phone: string | null; source: string; resumeName: string | null }
  jobOpening: { id: string; title: string }
  _count: { interviews: number }
}
export interface InterviewRow {
  id: string; round: number; scheduledFor: string; mode: string; status: string; feedback: string | null; rating: number | null
  application: { candidate: { firstName: string; lastName: string }; jobOpening: { title: string } }
}
