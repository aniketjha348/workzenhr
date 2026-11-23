// Shared types for the performance modules.
export interface ReviewRow {
  id: string; cycle: string; status: string; selfRating: number | null; managerRating: number | null; overallRating: number | null
  strengths: string | null; improvements: string | null; summary: string | null; dueDate: string | null
  employee: { id: string; firstName: string; lastName: string; employeeCode: string; department: { name: string } | null }
}
export interface GoalRow {
  id: string; title: string; description: string | null; progress: number; status: string; dueDate: string | null; metric: string | null
  employee: { id: string; firstName: string; lastName: string; employeeCode: string }
}
