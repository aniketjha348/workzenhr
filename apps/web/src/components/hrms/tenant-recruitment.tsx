"use client"
// Recruitment ATS - jobs, pipeline (kanban), candidates, interviews
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate, fmtDateTime, money } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, EmployeeAvatar, EmptyState, LoadingRows, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Plus, Loader2, Trash2, CalendarClock, ChevronLeft, ChevronRight } from "lucide-react"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { JobDialog } from "./tenant-recruitment/job-dialog"
import { CandidateDialog } from "./tenant-recruitment/candidate-dialog"
import { ScheduleInterviewDialog, FeedbackDialog } from "./tenant-recruitment/interview-dialogs"
import { STAGES, type JobRow, type AppRow, type InterviewRow } from "./tenant-recruitment/types"

const PIPELINE_PAGE_SIZE = 100

export function RecruitmentPage() {
  const { data: jobData, loading: jobsLoading, error, refresh } = useApi<{ total: number; jobs: JobRow[] }>("/api/v1/tenant/recruitment/jobs?pageSize=100")
  const [page, setPage] = useState(1)
  const { data: appData, refresh: refreshApps } = useApi<{ total: number; applications: AppRow[]; stageCounts?: Record<string, number> }>(
    `/api/v1/tenant/recruitment/applications?page=${page}&pageSize=${PIPELINE_PAGE_SIZE}`,
  )
  const { data: interviewData, refresh: refreshInterviews } = useApi<{ total: number; interviews: InterviewRow[] }>("/api/v1/tenant/recruitment/interviews?pageSize=100")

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
                      <span className="text-xs text-stone-400 tabular-nums" title={`${apps.length} shown on this page`}>{appData?.stageCounts?.[stage] ?? apps.length}</span>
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
                            <select
                              key={`${a.id}-${stage}`}
                              aria-label={`Move ${a.candidate.firstName} ${a.candidate.lastName} to another stage`}
                              defaultValue=""
                              onChange={(e) => { const next = e.target.value; if (next) void moveStage(a, next) }}
                              className="h-8 rounded border border-stone-200 bg-white px-1.5 text-base text-stone-600 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600/30 sm:text-xs"
                            >
                              <option value="">Move to…</option>
                              {STAGES.filter((s) => s !== stage).map((s) => (
                                <option key={s} value={s}>{s.toLowerCase().replace(/_/g, " ")}</option>
                              ))}
                            </select>
                          </div>
                          {stage === "INTERVIEW" && (
                            <button onClick={() => setInterviewOpen({ app: a })} className="mt-1.5 flex w-full items-center justify-center gap-1 rounded bg-stone-50 py-1 text-[11px] font-medium text-stone-600 hover:bg-emerald-50 hover:text-emerald-700">
                              <CalendarClock className="h-3 w-3" />Schedule interview
                            </button>
                          )}
                        </li>
                      ))}
                      {apps.length === 0 && <li className="py-6 text-center text-xs text-stone-300">No one in this stage on this page</li>}
                    </ul>
                  </div>
                )
              })}
            </div>
          )}
          {appData && appData.total > PIPELINE_PAGE_SIZE && (
            <div className="mt-3 flex flex-wrap items-center justify-between gap-2 text-sm text-stone-500">
              <span className="tabular-nums">
                Showing {(page - 1) * PIPELINE_PAGE_SIZE + 1}–{Math.min(page * PIPELINE_PAGE_SIZE, appData.total)} of {appData.total} applications · most recently updated first
              </span>
              <div className="flex items-center gap-1">
                <Button variant="outline" size="icon" className="h-8 w-8" disabled={page <= 1} onClick={() => setPage((p) => Math.max(1, p - 1))} aria-label="Previous applications page">
                  <ChevronLeft className="h-4 w-4" aria-hidden="true" />
                </Button>
                <span className="px-2 tabular-nums">{page} / {Math.max(1, Math.ceil(appData.total / PIPELINE_PAGE_SIZE))}</span>
                <Button variant="outline" size="icon" className="h-8 w-8" disabled={page >= Math.ceil(appData.total / PIPELINE_PAGE_SIZE)} onClick={() => setPage((p) => p + 1)} aria-label="Next applications page">
                  <ChevronRight className="h-4 w-4" aria-hidden="true" />
                </Button>
              </div>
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
      <ScheduleInterviewDialog interview={interviewOpen} onOpenChange={(v) => !v && setInterviewOpen(null)} onDone={() => { refreshInterviews(); refreshApps() }} />
      <FeedbackDialog interview={feedbackOpen} onOpenChange={(v) => !v && setFeedbackOpen(null)} onDone={() => { refreshInterviews(); refreshApps() }} />
    </div>
  )
}
