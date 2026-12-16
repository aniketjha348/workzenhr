// Performance module DTOs (split from `@/lib/types` per plan §6 — the
// `Performance` section moves here verbatim; `@/lib/types` is not edited in
// this wave and its copies are deleted when the types split lands in W23).

export interface PerformanceReviewDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  reviewerId: string | null;
  reviewerName: string | null;
  cycleName: string;
  periodStart: string;
  periodEnd: string;
  status: string;
  dueDate: string | null;
  ratings: Record<string, number> | null;
  overallRating: number | null;
  strengths: string | null;
  improvements: string | null;
  employeeComment: string | null;
  submittedAt: string | null;
  acknowledgedAt: string | null;
}

export interface GoalDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  title: string;
  description: string | null;
  metric: string;
  targetValue: number;
  currentValue: number;
  unit: string | null;
  progress: number;
  status: string;
  quarter: string;
  dueDate: string | null;
}
