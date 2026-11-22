"use client"
// Recruitment ATS — jobs, pipeline (kanban), candidates, interviews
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
import { fmtDate, fmtDateTime, money } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, EmployeeAvatar, EmptyState, LoadingRows, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { UserSearch, Plus, Loader2, Trash2, CalendarClock, ChevronRight, Briefcase } from "lucide-react"
import { cn } from "@/lib/utils"

const STAGES = ["APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"] as const

interface JobRow {
  id: string; title: string; location: string | null; employmentType: string; openings: number
  minSalary: number | null; maxSalary: number | null; status: string; description: string | null
  department: { name: string } | null; hiringManager: { firstName: string; lastName: string } | null
  _count: { applications: number }
}
interface AppRow {
  id: string; stage: string; rating: number | null; notes: string | null; appliedAt: string; updatedAt: string
  candidate: { id: string; firstName: string; lastName: string; email: string; phone: string | null; source: string; resumeName: string | null }
  jobOpening: { id: string; title: string }
  _count: { interviews: number }
}
interface InterviewRow {
  id: string; round: number; scheduledFor: string; mode: string; status: string; feedback: string | null; rating: number | null
  application: { candidate: { firstName: string; lastName: string }; jobOpening: { title: string } }
}

export function RecruitmentPage() {
  const { data: jobData, loading: jobsLoading, error, refresh } = useApi<{ total: number; jobs: JobRow[] }>("/api/v1/tenant/recruitment/jobs?pageSize=100")
  const { data: appData, refresh: refreshApps } = useApi<{ total: number; applications: AppRow[] }>("/api/v1/tenant/recruitment/applications?pageSize=200")
  const { data: interviewData, refresh: refreshInterviews } = useApi<{ total: number; interviews: InterviewRow[] }>("/api/v1/tenant/recruitment/interviews?pageSize=100")
  const { data: empList } = useApi<{ employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }> }>("/api/v1/tenant/employees?pageSize=200")

  const [jobOpen, setJobOpen] = useState(false)
  const [candOpen, setCandOpen] = useState(false)
  const [interviewOpen, setInterviewOpen] = useState<{ app: AppRow } | null>(null)
  const [feedbackOpen, setFeedbackOpen] = useState<InterviewRow | null>(null)
  const [working, setWorking] = useState(false)

  const moveStage = async (app: AppRow, stage: string) => {
    try {
      const res = await mutate<{ message: string }>(`/api/v1/tenant/recruitment/applications/${app.id}`, "PATCH", { stage })
      toast.success(res.message)
      refreshApps()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    }
  }

  const jobColumns: Column<JobRow>[] = [
    { key: "title", header: "Role", sortValue: (r) => r.title, render: (r) => <div><p className="font-medium">{r.title}</p><p className="text-xs text-stone-400">{r.department?.name || "—"} · {r.location || "—"}</p></div> },
    { key: "type", header: "Type", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.employmentType.replace(/_/g, " ").toLowerCase()}</span> },
    { key: "openings", header: "Openings", sortValue: (r) => r.openings, render: (r) => <span className="tabular-nums">{r.openings}</span> },
    { key: "apps", header: "Applicants", sortValue: (r) => r._count.applications, render: (r) => <span className="tabular-nums">{r._count.applications}</span> },
    { key: "salary", header: "Range", hideOnMobile: true, render: (r) => r.minSalary ? <span className="text-xs text-stone-500 tabular-nums">{money(r.minSalary)}–{money(r.maxSalary)}</span> : <span className="text-stone-300">—</span> },
    { key: "status", header: "Status", render: (r) => <StatusBadge status={r.status} /> },
    { key: "actions", header: "", render: (r) => (
      <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-400 hover:text-rose-600" disabled={r._count.applications > 0}
        onClick={async () => { try { await mutate(`/api/v1/tenant/recruitment/jobs/${r.id}`, "DELETE"); toast.success("Job removed"); refresh() } catch (e) { toast.error(e instanceof Error ? e.message : "Failed") } }} aria-label={`Delete ${r.title}`}>
        <Trash2 className="h-3.5 w-3.5" />
      </Button>
    ), className: "text-right" },
  ]

  const interviewColumns: Column<InterviewRow>[] = [
    { key: "who", header: "Candidate", render: (r) => <div><p className="font-medium">{r.application.candidate.firstName} {r.application.candidate.lastName}</p><p className="text-xs text-stone-400">{r.application.jobOpening.title}</p></div> },
    { key: "round", header: "Round", render: (r) => <span className="tabular-nums">R{r.round}</span> },
    { key: "when", header: "Scheduled", sortValue: (r) => r.scheduledFor, render: (r) => <span className="text-xs text-stone-500">{fmtDateTime(r.scheduledFor)}</span> },
    { key: "mode", header: "Mode", hideOnMobile: true, render: (r) => <span className="text-xs">{r.mode}</span> },
    { key: "status", header: "Status", render: (r) => <StatusBadge status={r.status} /> },
    { key: "actions", header: "", render: (r) => r.status === "SCHEDULED" ? (
      <Button size="sm" variant="outline" className="h-7 text-xs" onClick={() => setFeedbackOpen(r)}>Record feedback</Button>
    ) : r.rating ? <span className="text-xs text-amber-600">{"★".repeat(r.rating)}</span> : null, className: "text-right" },
  ]

  return (
    <div className="space-y-5">
      <PageHeader
        title="Recruitment"
        description="Job openings, candidate pipelines, interviews and structured feedback."
        breadcrumbs={["Grow", "Recruitment"]}
        actions={<div className="flex gap-2">
          <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setCandOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Add candidate</Button>
          <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setJobOpen(true)}><Plus className="mr-1.5 h-4 w-4" />New job opening</Button>
        </div>}
      />

      <Tabs defaultValue="pipeline">
        <TabsList className="h-auto flex-wrap">
          <TabsTrigger value="pipeline">Pipeline</TabsTrigger>
          <TabsTrigger value="jobs">Job openings</TabsTrigger>
          <TabsTrigger value="interviews">Interviews</TabsTrigger>
        </TabsList>

        <TabsContent value="pipeline" className="mt-4">
          {jobsLoading ? <LoadingRows rows={6} /> : (
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3">
              {STAGES.filter((s) => s !== "REJECTED" || (appData?.applications || []).some((a) => a.stage === "REJECTED")).map((stage) => {
                const apps = (appData?.applications || []).filter((a) => a.stage === stage)
                return (
                  <div key={stage} className="rounded-lg border border-stone-200 bg-white">
                    <div className="flex items-center justify-between border-b border-stone-100 px-4 py-2.5">
                      <StatusPill status={stage} />
                      <span className="text-xs text-stone-400 tabular-nums">{apps.length}</span>
                    </div>
                    <ul className="max-h-80 space-y-1.5 overflow-y-auto p-2 custom-scrollbar">
                      {apps.map((a) => (
                        <li key={a.id} className="group rounded-md border border-stone-100 p-2.5 hover:border-stone-200">
                          <div className="flex items-center gap-2">
                            <EmployeeAvatar name={`${a.candidate.firstName} ${a.candidate.lastName}`} id={a.candidate.id} size="sm" />
                            <div className="min-w-0 flex-1">
                              <p className="truncate text-sm font-medium">{a.candidate.firstName} {a.candidate.lastName}</p>
                              <p className="truncate text-xs text-stone-400">{a.jobOpening.title}</p>
                            </div>
                          </div>
                          <div className="mt-2 flex items-center justify-between">
                            <span className="text-[10px] text-stone-400">{a.candidate.source.replace(/_/g, " ").toLowerCase()}{a._count.interviews ? ` · ${a._count.interviews} interview(s)` : ""}</span>
                            <div className="flex gap-1 opacity-0 transition-opacity group-hover:opacity-100">
                              {STAGES.filter((s) => s !== stage).slice(0, 2).map((s) => (
                                <button key={s} onClick={() => moveStage(a, s)} className="rounded bg-stone-100 px-1.5 py-0.5 text-[10px] font-medium text-stone-600 hover:bg-emerald-50 hover:text-emerald-700">
                                  → {s.toLowerCase().replace(/_/g, " ")}
                                </button>
                              ))}
                            </div>
                          </div>
                          {stage === "INTERVIEW" && (
                            <button onClick={() => setInterviewOpen({ app: a })} className="mt-1.5 flex w-full items-center justify-center gap-1 rounded bg-stone-50 py-1 text-[11px] font-medium text-stone-600 hover:bg-emerald-50 hover:text-emerald-700">
                              <CalendarClock className="h-3 w-3" />Schedule interview
                            </button>
                          )}
                        </li>
                      ))}
                      {apps.length === 0 && <li className="py-6 text-center text-xs text-stone-300">Empty stage</li>}
                    </ul>
                  </div>
                )
              })}
            </div>
          )}
        </TabsContent>

        <TabsContent value="jobs" className="mt-4">
          <DataTable columns={jobColumns} rows={jobData?.jobs || []} loading={jobsLoading} error={error} onRetry={refresh} pageSize={10}
            searchKeys={(r) => `${r.title} ${r.department?.name || ""} ${r.location || ""}`}
            filters={[{ key: "status", label: "status", options: ["OPEN", "ON_HOLD", "CLOSED"].map((s) => ({ value: s, label: s.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) })) }]}
            emptyTitle="No job openings" emptyDescription="Post your first role to start collecting candidates."
            emptyAction={<Button size="sm" onClick={() => setJobOpen(true)}><Plus className="mr-1.5 h-4 w-4" />New job opening</Button>} />
        </TabsContent>

        <TabsContent value="interviews" className="mt-4">
          <DataTable columns={interviewColumns} rows={interviewData?.interviews || []} pageSize={10}
            searchKeys={(r) => `${r.application.candidate.firstName} ${r.application.candidate.lastName} ${r.application.jobOpening.title}`}
            emptyTitle="No interviews scheduled" emptyDescription="Schedule interviews from the pipeline view." />
        </TabsContent>
      </Tabs>

      <JobDialog open={jobOpen} onOpenChange={setJobOpen} onDone={refresh} />
      <CandidateDialog open={candOpen} onOpenChange={setCandOpen} jobs={jobData?.jobs || []} onDone={() => { refreshApps(); refresh() }} />
      <ScheduleInterviewDialog interview={interviewOpen} onOpenChange={(v) => !v && setInterviewOpen(null)} employees={empList?.employees || []} onDone={() => { refreshInterviews(); refreshApps() }} />
      <FeedbackDialog interview={feedbackOpen} onOpenChange={(v) => !v && setFeedbackOpen(null)} onDone={() => { refreshInterviews(); refreshApps() }} />
    </div>
  )
}

function JobDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [form, setForm] = useState({ title: "", location: "", employmentType: "FULL_TIME", openings: "1", minSalary: "", maxSalary: "", description: "" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      await mutate("/api/v1/tenant/recruitment/jobs", "POST", {
        title: form.title, location: form.location || null, employmentType: form.employmentType,
        openings: parseInt(form.openings) || 1,
        minSalary: form.minSalary ? parseInt(form.minSalary) : null, maxSalary: form.maxSalary ? parseInt(form.maxSalary) : null,
        description: form.description || null,
      })
      toast.success("Job opening created")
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
      <DialogContent className="sm:max-w-lg">
        <DialogHeader><DialogTitle>New job opening</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Title *</Label><Input value={form.title} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} className="border-stone-200" placeholder="Senior Frontend Engineer" /></div>
            <div className="space-y-1"><Label>Location</Label><Input value={form.location} onChange={(e) => setForm((f) => ({ ...f, location: e.target.value }))} className="border-stone-200" placeholder="Bengaluru / Remote" /></div>
          </div>
          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1">
              <Label>Type</Label>
              <Select value={form.employmentType} onValueChange={(v) => setForm((f) => ({ ...f, employmentType: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="FULL_TIME">Full-time</SelectItem><SelectItem value="PART_TIME">Part-time</SelectItem><SelectItem value="CONTRACT">Contract</SelectItem><SelectItem value="INTERN">Intern</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1"><Label>Openings</Label><Input type="number" value={form.openings} onChange={(e) => setForm((f) => ({ ...f, openings: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Min ₹</Label><Input type="number" value={form.minSalary} onChange={(e) => setForm((f) => ({ ...f, minSalary: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Max ₹</Label><Input type="number" value={form.maxSalary} onChange={(e) => setForm((f) => ({ ...f, maxSalary: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label>Description</Label><Textarea rows={3} value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.title} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Create</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function CandidateDialog({ open, onOpenChange, jobs, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; jobs: JobRow[]; onDone: () => void }) {
  const [form, setForm] = useState({ firstName: "", lastName: "", email: "", phone: "", source: "CAREER_PAGE", jobOpeningId: "", resumeName: "" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message?: string }>("/api/v1/tenant/recruitment/candidates", "POST", {
        ...form, phone: form.phone || null, resumeName: form.resumeName || null, jobOpeningId: form.jobOpeningId || undefined,
      })
      toast.success(res.message || "Candidate added")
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
      <DialogContent className="sm:max-w-lg">
        <DialogHeader><DialogTitle>Add candidate</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>First name *</Label><Input value={form.firstName} onChange={(e) => setForm((f) => ({ ...f, firstName: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Last name *</Label><Input value={form.lastName} onChange={(e) => setForm((f) => ({ ...f, lastName: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Email *</Label><Input type="email" value={form.email} onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Phone</Label><Input value={form.phone} onChange={(e) => setForm((f) => ({ ...f, phone: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label>Source</Label>
              <Select value={form.source} onValueChange={(v) => setForm((f) => ({ ...f, source: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="CAREER_PAGE">Career page</SelectItem><SelectItem value="REFERRAL">Referral</SelectItem><SelectItem value="LINKEDIN">LinkedIn</SelectItem><SelectItem value="AGENCY">Agency</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label>Add to job <span className="text-stone-400">(optional)</span></Label>
              <Select value={form.jobOpeningId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, jobOpeningId: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue placeholder="None" /></SelectTrigger>
                <SelectContent>{jobs.filter((j) => j.status === "OPEN").map((j) => <SelectItem key={j.id} value={j.id}>{j.title}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.firstName || !form.lastName || !form.email} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}<UserSearch className="mr-2 h-4 w-4" />Add candidate</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function ScheduleInterviewDialog({ interview, onOpenChange, employees, onDone }: { interview: { app: AppRow } | null; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string }>; onDone: () => void }) {
  const [form, setForm] = useState({ round: "1", scheduledFor: "", mode: "VIDEO", interviewerId: "" })
  const [working, setWorking] = useState(false)
  if (!interview) return null
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/recruitment/interviews", "POST", {
        applicationId: interview.app.id, round: parseInt(form.round) || 1,
        scheduledFor: new Date(form.scheduledFor).toISOString(), mode: form.mode, interviewerId: form.interviewerId || null,
      })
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
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Schedule interview — {interview.app.candidate.firstName} {interview.app.candidate.lastName}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Round</Label><Input type="number" value={form.round} onChange={(e) => setForm((f) => ({ ...f, round: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1">
              <Label>Mode</Label>
              <Select value={form.mode} onValueChange={(v) => setForm((f) => ({ ...f, mode: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="VIDEO">Video</SelectItem><SelectItem value="PHONE">Phone</SelectItem><SelectItem value="ONSITE">Onsite</SelectItem></SelectContent>
              </Select>
            </div>
          </div>
          <div className="space-y-1"><Label>Date & time *</Label><Input type="datetime-local" value={form.scheduledFor} onChange={(e) => setForm((f) => ({ ...f, scheduledFor: e.target.value }))} className="border-stone-200" /></div>
          <div className="space-y-1">
            <Label>Interviewer</Label>
            <Select value={form.interviewerId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, interviewerId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select interviewer" /></SelectTrigger>
              <SelectContent className="max-h-56">{employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}</SelectContent>
            </Select>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.scheduledFor} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Schedule</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function FeedbackDialog({ interview, onOpenChange, onDone }: { interview: InterviewRow | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [feedback, setFeedback] = useState("")
  const [rating, setRating] = useState("4")
  const [working, setWorking] = useState(false)
  if (!interview) return null
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>(`/api/v1/tenant/recruitment/interviews/${interview.id}`, "PATCH", { status: "COMPLETED", feedback: feedback || null, rating: parseInt(rating) })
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
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Interview feedback — {interview.application.candidate.firstName} {interview.application.candidate.lastName}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Rating</Label>
            <Select value={rating} onValueChange={setRating}>
              <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent>{[1, 2, 3, 4, 5].map((n) => <SelectItem key={n} value={String(n)}>{"★".repeat(n)} ({n})</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label>Feedback</Label><Textarea rows={4} value={feedback} onChange={(e) => setFeedback(e.target.value)} className="border-stone-200" placeholder="Strengths, concerns, recommendation…" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Submit feedback</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
