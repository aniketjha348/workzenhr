"use client";

// Performance — Cycles tab: the overview rollup (cycle progress, my goals,
// my reviews) plus the issue #113 cycle engine dashboard (stage-based
// cycles, 360 feedback inbox, HR template builder).
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Award, CalendarDays, ClipboardCheck, MessagesSquare, Plus, Settings2, Target, TrendingUp, UserRound, Users2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { fmtDate } from "@/shared/utils/format";
import type { Feedback360DTO, GoalDTO, PerformanceReviewDTO, ReviewCycleDTO } from "@/modules/performance/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Progress } from "@/components/ui/progress";
import { CYCLE_STAGE_LABELS } from "./performance-constants";
import { CreateCycleDialog } from "./CreateCycleDialog";
import { TemplateBuilderDialog } from "./TemplateBuilderDialog";
import { CycleDetailDialog } from "./CycleDetailDialog";
import { SubmitFeedbackDialog } from "./SubmitFeedbackDialog";

// ---------- Cycles overview ----------

interface PerformanceOverview {
  cycles: { cycleName: string; total: number; submitted: number; acknowledged: number }[];
  myGoals: GoalDTO[];
  myReviews: PerformanceReviewDTO[];
}

function CycleCard({ cycle: c }: { cycle: PerformanceOverview["cycles"][number] }) {
  const pct = c.total ? Math.round((c.submitted / c.total) * 100) : 0;
  return (
    <Card className="p-0 shadow-xs">
      <CardContent className="space-y-3 p-4">
        <div className="flex items-center justify-between">
          <h3 className="font-semibold">{c.cycleName}</h3>
          <Badge variant="secondary">{c.total} reviews</Badge>
        </div>
        <div>
          <div className="mb-1.5 flex items-center justify-between text-xs">
            <span className="text-muted-foreground">Submitted</span>
            <span className="font-medium tabular-nums">{c.submitted}/{c.total} · {pct}%</span>
          </div>
          <Progress value={pct} aria-label={`Reviews submitted for ${c.cycleName}: ${c.submitted} of ${c.total}`} className="h-2" />
        </div>
        <p className="text-xs text-muted-foreground">{c.acknowledged} acknowledged by employees</p>
      </CardContent>
    </Card>
  );
}

// ---------- Cycle engine (#113) ----------

function CycleEngineCard({ cycle, onOpen }: { cycle: ReviewCycleDTO; onOpen: () => void }) {
  return (
    <Card className="p-0 shadow-xs">
      <CardContent className="space-y-3 p-4">
        <div className="flex items-start justify-between gap-2">
          <div className="min-w-0">
            <h3 className="truncate font-semibold">{cycle.name}</h3>
            <p className="mt-0.5 text-xs text-muted-foreground">
              {cycle.templateName ?? "Template"} · {fmtDate(cycle.periodStart)} – {fmtDate(cycle.periodEnd)}
            </p>
          </div>
          <StatusBadge value={cycle.stage} />
        </div>
        <div>
          <div className="mb-1.5 flex items-center justify-between text-xs">
            <span className="text-muted-foreground">Completion</span>
            <span className="font-medium tabular-nums">{cycle.completionPct}%</span>
          </div>
          <Progress value={cycle.completionPct} aria-label={`Cycle ${cycle.name} completion: ${cycle.completionPct}%`} className="h-2" />
        </div>
        <div className="flex flex-wrap gap-1.5">
          <Badge variant="outline" className="text-xs">{cycle.participants} participants</Badge>
          <Badge variant="outline" className="text-xs">{cycle.shared} shared</Badge>
          <Badge variant="outline" className="text-xs">{cycle.acknowledged} acknowledged</Badge>
          {cycle.myStage && (
            <Badge variant="secondary" className="text-xs">
              You: {CYCLE_STAGE_LABELS[cycle.myStage] ?? cycle.myStage}
            </Badge>
          )}
        </div>
        <div className="flex justify-end">
          <Button size="sm" variant="outline" onClick={onOpen}>Open cycle</Button>
        </div>
      </CardContent>
    </Card>
  );
}

export function CyclesTab() {
  const permissions = usePermissions();
  const canManage = hasPerm(permissions, "performance:manage_cycles");
  const [createOpen, setCreateOpen] = useState(false);
  const [templatesOpen, setTemplatesOpen] = useState(false);
  const [openCycleId, setOpenCycleId] = useState<string | null>(null);
  const [feedbackRequest, setFeedbackRequest] = useState<Feedback360DTO | null>(null);

  const overviewQ = useQuery({
    queryKey: ["performance-overview"],
    queryFn: () => api.get<PerformanceOverview>("/api/v1/tenant/performance/overview"),
  });
  const cyclesQ = useQuery({
    queryKey: ["performance-cycles"],
    queryFn: () => api.get<ReviewCycleDTO[]>("/api/v1/tenant/performance/cycles"),
  });
  const myFeedbackQ = useQuery({
    queryKey: ["performance-my-feedback"],
    queryFn: () => api.get<Feedback360DTO[]>("/api/v1/tenant/performance/feedback/mine"),
  });

  if (overviewQ.error) return <InlineErrorMessage message={overviewQ.error.message} error={overviewQ.error} />;
  if (overviewQ.isLoading) return <KpiSkeleton count={3} />;
  const data = overviewQ.data;
  if (!data) return null;

  const totalReviews = data.cycles.reduce((s, c) => s + c.total, 0);
  const totalSubmitted = data.cycles.reduce((s, c) => s + c.submitted, 0);
  const myFeedback = myFeedbackQ.data ?? [];
  const cycles = cyclesQ.data ?? [];

  return (
    <div className="space-y-4">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard label="Active cycles" value={data.cycles.length} icon={ClipboardCheck} iconClassName="text-primary-strong" />
        <StatCard label="Reviews total" value={totalReviews} icon={Users2} iconClassName="text-primary-strong" />
        <StatCard label="Submitted" value={totalSubmitted} hint={`${totalReviews ? Math.round((totalSubmitted / totalReviews) * 100) : 0}% of all reviews`} icon={TrendingUp} iconClassName="text-primary-strong" />
        <StatCard label="My open goals" value={data.myGoals.filter((g) => g.status !== "COMPLETED").length} icon={Target} iconClassName="text-warning" />
      </div>

      <section className="space-y-3">
        <h2 className="text-sm font-semibold">Review cycles</h2>
        {data.cycles.length === 0 ? (
          <EmptyState icon={ClipboardCheck} title="No cycles yet" description="Ask HR to start a review cycle to see progress here." />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {data.cycles.map((c) => (
              <CycleCard key={c.cycleName} cycle={c} />
            ))}
          </div>
        )}
      </section>

      {myFeedback.length > 0 && (
        <section className="space-y-2">
          <h2 className="flex items-center gap-1.5 text-sm font-semibold">
            <MessagesSquare className="h-4 w-4 text-primary-strong" /> 360 feedback waiting for you
          </h2>
          <ul className="space-y-1.5">
            {myFeedback.map((request) => (
              <li key={request.id} className="flex flex-wrap items-center justify-between gap-2 rounded-lg border p-3">
                <span className="min-w-0">
                  <span className="block truncate text-sm font-medium">{request.revieweeName ?? request.revieweeEmployeeId}</span>
                  <span className="text-xs text-muted-foreground">
                    {request.relation} · {request.anonymous ? "anonymous" : "named"} · due with the cycle
                  </span>
                </span>
                <Button size="sm" onClick={() => setFeedbackRequest(request)}>Give feedback</Button>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-semibold">Review cycle dashboard</h2>
          {canManage && (
            <div className="flex gap-2">
              <Button size="sm" variant="outline" onClick={() => setTemplatesOpen(true)}>
                <Settings2 className="mr-1.5 h-4 w-4" /> Templates
              </Button>
              <Button size="sm" onClick={() => setCreateOpen(true)}>
                <Plus className="mr-1.5 h-4 w-4" /> New cycle
              </Button>
            </div>
          )}
        </div>
        {cyclesQ.error ? (
          <InlineErrorMessage message={cyclesQ.error.message} error={cyclesQ.error} onRetry={() => void cyclesQ.refetch()} />
        ) : cyclesQ.isLoading ? (
          <p className="text-sm text-muted-foreground">Loading cycles…</p>
        ) : cycles.length === 0 ? (
          <EmptyState
            icon={ClipboardCheck}
            title="No review cycles yet"
            description={canManage ? "Launch a cycle from an appraisal template to collect self, manager and 360 feedback." : "Your HR team has not launched a review cycle yet."}
            action={canManage ? <Button onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" /> New cycle</Button> : undefined}
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {cycles.map((cycle) => (
              <CycleEngineCard key={cycle.id} cycle={cycle} onOpen={() => setOpenCycleId(cycle.id)} />
            ))}
          </div>
        )}
      </section>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card className="p-0 shadow-xs">
          <CardContent className="p-4">
            <div className="mb-3 flex items-center gap-2">
              <Target className="h-4 w-4 text-primary-strong" />
              <h3 className="text-sm font-semibold">My goals</h3>
            </div>
            {data.myGoals.length === 0 ? (
              <p className="py-4 text-sm text-muted-foreground">No goals assigned to you yet.</p>
            ) : (
              <ul className="space-y-2.5">
                {data.myGoals.slice(0, 6).map((g) => (
                  <li key={g.id} className="flex items-center justify-between gap-3 text-sm">
                    <div className="min-w-0">
                      <p className="truncate font-medium">{g.title}</p>
                      <p className="text-xs text-muted-foreground">{g.quarter} · {g.progress}% complete</p>
                    </div>
                    <StatusBadge value={g.status} />
                  </li>
                ))}
              </ul>
            )}
          </CardContent>
        </Card>
        <Card className="p-0 shadow-xs">
          <CardContent className="p-4">
            <div className="mb-3 flex items-center gap-2">
              <Award className="h-4 w-4 text-primary-strong" />
              <h3 className="text-sm font-semibold">My reviews</h3>
            </div>
            {data.myReviews.length === 0 ? (
              <p className="py-4 text-sm text-muted-foreground">No reviews about you yet.</p>
            ) : (
              <ul className="space-y-2.5">
                {data.myReviews.slice(0, 6).map((r) => (
                  <li key={r.id} className="flex items-center justify-between gap-3 text-sm">
                    <div className="min-w-0">
                      <p className="truncate font-medium">{r.cycleName}</p>
                      <p className="text-xs text-muted-foreground">
                        Reviewer: {r.reviewerName ?? "Unassigned"}{r.overallRating != null ? ` · ${r.overallRating.toFixed(1)} / 5` : ""}
                      </p>
                    </div>
                    <StatusBadge value={r.status} />
                  </li>
                ))}
              </ul>
            )}
          </CardContent>
        </Card>
      </div>

      <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
        <CalendarDays className="h-3.5 w-3.5" />
        <UserRound className="h-3.5 w-3.5" />
        Open the Reviews tab to fill in or acknowledge any review.
      </p>

      {createOpen && <CreateCycleDialog open onOpenChange={setCreateOpen} />}
      {templatesOpen && <TemplateBuilderDialog open onOpenChange={setTemplatesOpen} />}
      {openCycleId && <CycleDetailDialog cycleId={openCycleId} onClose={() => setOpenCycleId(null)} />}
      {feedbackRequest && <SubmitFeedbackDialog request={feedbackRequest} onClose={() => setFeedbackRequest(null)} />}
    </div>
  );
}
