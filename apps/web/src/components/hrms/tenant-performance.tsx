"use client"
// Performance - review cycles and goals
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { useApi, mutate } from "@/lib/client/api"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, StatCard, DataTable, EmployeeAvatar, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Target, Plus } from "lucide-react"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { NewReviewDialog, ReviewFeedbackDialog } from "./tenant-performance/review-dialogs"
import { NewGoalDialog, GoalProgressDialog } from "./tenant-performance/goal-dialogs"
import type { ReviewRow, GoalRow } from "./tenant-performance/types"

export function PerformancePage({ role, employeeId }: { role: string; employeeId: string | null }) {
  const canManage = ["OWNER", "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD"].includes(role)
  const isEmployee = role === "EMPLOYEE"
  const { data, loading, error, refresh } = useApi<{ total: number; reviews: ReviewRow[] }>("/api/v1/tenant/performance/reviews?pageSize=100")
  const { data: goalData, refresh: refreshGoals } = useApi<{ total: number; goals: GoalRow[] }>("/api/v1/tenant/performance/goals?pageSize=100")

  const [newReview, setNewReview] = useState(false)
  const [newGoal, setNewGoal] = useState(false)
  const [feedback, setFeedback] = useState<ReviewRow | null>(null)
  const [goalProgress, setGoalProgress] = useState<GoalRow | null>(null)
  const [working, setWorking] = useState(false)

  const reviewColumns: Column<ReviewRow>[] = [
    { key: "emp", header: "Employee", sortValue: (r) => r.employee.firstName, render: (r) => (
      <div className="flex items-center gap-2.5">
        <EmployeeAvatar name={`${r.employee.firstName} ${r.employee.lastName}`} id={r.employee.employeeCode} size="sm" />
        <div><p className="font-medium">{r.employee.firstName} {r.employee.lastName}</p><p className="text-xs text-stone-400">{r.cycle}{r.employee.department ? ` · ${r.employee.department.name}` : ""}</p></div>
      </div>
    ) },
    { key: "self", header: "Self", hideOnMobile: true, render: (r) => r.selfRating ? <span className="text-amber-500">{"★".repeat(r.selfRating)}</span> : <span className="text-stone-300">—</span> },
    { key: "mgr", header: "Manager", hideOnMobile: true, render: (r) => r.managerRating ? <span className="text-amber-500">{"★".repeat(r.managerRating)}</span> : <span className="text-stone-300">—</span> },
    { key: "overall", header: "Overall", sortValue: (r) => r.overallRating || 0, render: (r) => r.overallRating ? <span className="font-medium text-amber-600">{"★".repeat(r.overallRating)}</span> : <span className="text-stone-300">—</span> },
    { key: "due", header: "Due", sortValue: (r) => r.dueDate || "", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{fmtDate(r.dueDate)}</span> },
    { key: "status", header: "Status", render: (r) => <StatusPill status={r.status} /> },
    { key: "actions", header: "", render: (r) => (
      <div className="flex justify-end gap-1.5">
        {canManage && r.status !== "COMPLETED" && <Button size="sm" variant="outline" className="h-7 text-xs" onClick={() => setFeedback(r)}>Review</Button>}
        {canManage && r.status === "ACTIVE" && <Button size="sm" variant="outline" className="h-7 text-xs" disabled={!r.managerRating && !r.selfRating} title={!r.managerRating && !r.selfRating ? "Add a rating in Review before completing" : undefined} onClick={async () => {
          const rating = r.managerRating ?? r.selfRating
          if (!rating) { toast.error("Add a rating in Review before completing"); return }
          if (!window.confirm(`Complete this review with an overall rating of ${rating}/5?`)) return
          try { await mutate(`/api/v1/tenant/performance/reviews/${r.id}`, "PATCH", { status: "COMPLETED", overallRating: rating }); toast.success("Review completed"); refresh() }
          catch (e) { toast.error(e instanceof Error ? e.message : "Failed") }
        }}>Complete</Button>}
      </div>
    ), className: "text-right" },
  ]

  const goalColumns: Column<GoalRow>[] = [
    { key: "goal", header: "Goal", sortValue: (r) => r.title, render: (r) => <div><p className="font-medium">{r.title}</p><p className="text-xs text-stone-400">{r.employee.firstName} {r.employee.lastName}{r.dueDate ? ` · due ${fmtDate(r.dueDate)}` : ""}</p></div> },
    { key: "progress", header: "Progress", sortValue: (r) => r.progress, render: (r) => (
      <div className="flex items-center gap-2">
        <div className="h-1.5 w-24 rounded-full bg-stone-100"><div className="h-1.5 rounded-full bg-emerald-600" style={{ width: `${r.progress}%` }} /></div>
        <span className="text-xs tabular-nums text-stone-500">{r.progress}%</span>
      </div>
    ) },
    { key: "status", header: "Status", render: (r) => <StatusPill status={r.status} /> },
    { key: "actions", header: "", render: (r) => (
      <div className="flex justify-end gap-1.5">
        <Button size="sm" variant="outline" className="h-7 text-xs" onClick={() => setGoalProgress(r)}>Update</Button>
        {canManage && <Button size="sm" variant="outline" className="h-7 text-xs text-rose-600" onClick={async () => {
          try { await mutate(`/api/v1/tenant/performance/goals/${r.id}`, "DELETE"); toast.success("Goal removed"); refreshGoals() } catch (e) { toast.error(e instanceof Error ? e.message : "Failed") }
        }}>Remove</Button>}
      </div>
    ), className: "text-right" },
  ]

  return (
    <div className="space-y-5">
      <PageHeader
        title="Performance"
        description={isEmployee ? "Your reviews and goals." : "Review cycles, ratings and goal tracking."}
        breadcrumbs={["Grow", "Performance"]}
        actions={canManage && <div className="flex gap-2">
          <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setNewGoal(true)}><Plus className="mr-1.5 h-4 w-4" />Assign goal</Button>
          <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setNewReview(true)}><Plus className="mr-1.5 h-4 w-4" />Start review</Button>
        </div>}
      />

      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <StatCard label="Reviews" value={data?.total ?? "—"} icon={<Target className="h-5 w-5" />} />
        <StatCard label="Completed" value={(data?.reviews || []).filter((r) => r.status === "COMPLETED").length} tone="positive" />
        <StatCard label="Goals" value={goalData?.total ?? "—"} />
        <StatCard label="Achieved" value={(goalData?.goals || []).filter((g) => g.status === "ACHIEVED").length} tone="positive" />
      </div>

      <Tabs defaultValue="reviews">
        <TabsList><TabsTrigger value="reviews">Reviews</TabsTrigger><TabsTrigger value="goals">Goals</TabsTrigger></TabsList>
        <TabsContent value="reviews" className="mt-4">
          <DataTable columns={reviewColumns} rows={data?.reviews || []} loading={loading} error={error} onRetry={refresh} pageSize={10}
            searchKeys={(r) => `${r.employee.firstName} ${r.employee.lastName} ${r.cycle} ${r.status}`}
            filters={[{ key: "status", label: "status", options: ["ACTIVE", "COMPLETED", "DRAFT"].map((s) => ({ value: s, label: s.toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) })) }]}
            emptyTitle="No reviews" emptyDescription="Start a review cycle to gather self and manager ratings."
            emptyAction={canManage ? <Button size="sm" onClick={() => setNewReview(true)}>Start review</Button> : undefined} />
        </TabsContent>
        <TabsContent value="goals" className="mt-4">
          <DataTable columns={goalColumns} rows={goalData?.goals || []} pageSize={10}
            searchKeys={(r) => `${r.title} ${r.employee.firstName} ${r.employee.lastName}`}
            emptyTitle="No goals" emptyDescription="Assign OKR-style goals with measurable progress." />
        </TabsContent>
      </Tabs>

      <NewReviewDialog open={newReview} onOpenChange={setNewReview} onDone={refresh} />
      <NewGoalDialog open={newGoal} onOpenChange={setNewGoal} onDone={refreshGoals} />
      <ReviewFeedbackDialog review={feedback} onOpenChange={(v) => !v && setFeedback(null)} onDone={refresh} />
      <GoalProgressDialog goal={goalProgress} onOpenChange={(v) => !v && setGoalProgress(null)} onDone={refreshGoals} />
    </div>
  )
}
