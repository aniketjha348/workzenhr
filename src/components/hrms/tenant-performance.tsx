"use client"
// Performance — review cycles and goals
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Textarea } from "@/components/ui/textarea"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, StatCard, DataTable, EmployeeAvatar, EmptyState, LoadingRows, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Target, Plus, Loader2, Trash2, Star } from "lucide-react"

interface ReviewRow {
  id: string; cycle: string; status: string; selfRating: number | null; managerRating: number | null; overallRating: number | null
  strengths: string | null; improvements: string | null; summary: string | null; dueDate: string | null
  employee: { id: string; firstName: string; lastName: string; employeeCode: string; department: { name: string } | null }
}
interface GoalRow {
  id: string; title: string; description: string | null; progress: number; status: string; dueDate: string | null; metric: string | null
  employee: { id: string; firstName: string; lastName: string; employeeCode: string }
}

export function PerformancePage({ role, employeeId }: { role: string; employeeId: string | null }) {
  const canManage = ["OWNER", "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD"].includes(role)
  const isEmployee = role === "EMPLOYEE"
  const { data, loading, error, refresh } = useApi<{ total: number; reviews: ReviewRow[] }>("/api/v1/tenant/performance/reviews?pageSize=100")
  const { data: goalData, refresh: refreshGoals } = useApi<{ total: number; goals: GoalRow[] }>("/api/v1/tenant/performance/goals?pageSize=100")
  const { data: empList } = useApi<{ employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }> }>(canManage && !isEmployee ? "/api/v1/tenant/employees?pageSize=200" : null)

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
        {canManage && r.status === "ACTIVE" && <Button size="sm" variant="outline" className="h-7 text-xs" onClick={async () => {
          try { await mutate(`/api/v1/tenant/performance/reviews/${r.id}`, "PATCH", { status: "COMPLETED", overallRating: r.managerRating || r.selfRating || 3 }); toast.success("Review completed"); refresh() }
          catch (e) { toast.error(e instanceof Error ? e.message : "Failed") }
        }}>Complete</Button>}
      </div>
    ), className: "text-right" },
  ]

  const goalColumns: Column<GoalRow>[] = [
    { key: "goal", header: "Goal", sortValue: (r) => r.title, render: (r) => <div><p className="font-medium">{r.title}</p><p className="text-xs text-stone-400">{r.employee.firstName} {r.employee.lastName}{r.dueDate ? ` · due ${fmtDate(r.dueDate)}` : ""}</p></div> },
    { key: "progress", header: "Progress", sortValue: (r) => r.progress, render: (r) => (
      <div className="flex items-center gap-2">
        <div className="h-1.5 w-24 rounded-full bg-stone-100"><div className="h-1.5 rounded-full bg-teal-600" style={{ width: `${r.progress}%` }} /></div>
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

      <NewReviewDialog open={newReview} onOpenChange={setNewReview} employees={empList?.employees || []} onDone={refresh} />
      <NewGoalDialog open={newGoal} onOpenChange={setNewGoal} employees={empList?.employees || []} onDone={refreshGoals} />
      <ReviewFeedbackDialog review={feedback} onOpenChange={(v) => !v && setFeedback(null)} onDone={refresh} />
      <GoalProgressDialog goal={goalProgress} onOpenChange={(v) => !v && setGoalProgress(null)} onDone={refreshGoals} />
    </div>
  )
}

function NewReviewDialog({ open, onOpenChange, employees, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string }>; onDone: () => void }) {
  const [form, setForm] = useState({ employeeId: "", cycle: `FY${new Date().getFullYear()}-H2`, dueDate: "" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/performance/reviews", "POST", { employeeId: form.employeeId, cycle: form.cycle, dueDate: form.dueDate || null })
      toast.success(res.message)
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Start performance review</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Employee</Label>
            <Select value={form.employeeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent className="max-h-56">{employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Cycle</Label><Input value={form.cycle} onChange={(e) => setForm((f) => ({ ...f, cycle: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Due date</Label><Input type="date" value={form.dueDate} onChange={(e) => setForm((f) => ({ ...f, dueDate: e.target.value }))} className="border-stone-200" /></div>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.employeeId} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Start</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function NewGoalDialog({ open, onOpenChange, employees, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string }>; onDone: () => void }) {
  const [form, setForm] = useState({ employeeId: "", title: "", description: "", target: "", dueDate: "" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/performance/goals", "POST", { employeeId: form.employeeId, title: form.title, description: form.description || null, target: form.target || null, dueDate: form.dueDate || null })
      toast.success(res.message)
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Assign goal</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Employee</Label>
            <Select value={form.employeeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent className="max-h-56">{employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label>Title *</Label><Input value={form.title} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} className="border-stone-200" placeholder="Ship design-system v2" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Target</Label><Input value={form.target} onChange={(e) => setForm((f) => ({ ...f, target: e.target.value }))} className="border-stone-200" placeholder="100%" /></div>
            <div className="space-y-1"><Label>Due date</Label><Input type="date" value={form.dueDate} onChange={(e) => setForm((f) => ({ ...f, dueDate: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label>Description</Label><Textarea rows={2} value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.employeeId || !form.title} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Assign</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function ReviewFeedbackDialog({ review, onOpenChange, onDone }: { review: ReviewRow | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [form, setForm] = useState({ managerRating: "4", strengths: "", improvements: "" })
  const [working, setWorking] = useState(false)
  if (!review) return null
  const submit = async () => {
    setWorking(true)
    try {
      await mutate(`/api/v1/tenant/performance/reviews/${review.id}`, "PATCH", {
        managerRating: parseInt(form.managerRating), strengths: form.strengths || null, improvements: form.improvements || null,
      })
      toast.success("Manager feedback saved")
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }
  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Manager review — {review.employee.firstName} {review.employee.lastName}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Rating</Label>
            <Select value={form.managerRating} onValueChange={(v) => setForm((f) => ({ ...f, managerRating: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent>{[1, 2, 3, 4, 5].map((n) => <SelectItem key={n} value={String(n)}><Star className="inline h-3 w-3 text-amber-500" /> {n} / 5</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label>Strengths</Label><Textarea rows={2} value={form.strengths} onChange={(e) => setForm((f) => ({ ...f, strengths: e.target.value }))} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Areas to improve</Label><Textarea rows={2} value={form.improvements} onChange={(e) => setForm((f) => ({ ...f, improvements: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function GoalProgressDialog({ goal, onOpenChange, onDone }: { goal: GoalRow | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [progress, setProgress] = useState(0)
  const [working, setWorking] = useState(false)
  if (!goal) return null
  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-sm">
        <DialogHeader><DialogTitle>Update goal progress</DialogTitle></DialogHeader>
        <p className="text-sm text-stone-600">{goal.title}</p>
        <div className="py-1">
          <input type="range" min={0} max={100} value={progress || goal.progress} onChange={(e) => setProgress(+e.target.value)} className="w-full accent-emerald-700" aria-label="Progress percent" />
          <p className="mt-1 text-center text-sm font-medium tabular-nums">{progress || goal.progress}%</p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={async () => {
            setWorking(true)
            try {
              await mutate(`/api/v1/tenant/performance/goals/${goal.id}`, "PATCH", { progress: progress || goal.progress })
              toast.success("Progress updated")
              onOpenChange(false)
              onDone()
            } catch (e) {
              toast.error(e instanceof Error ? e.message : "Failed")
            } finally {
              setWorking(false)
            }
          }} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">Save</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
