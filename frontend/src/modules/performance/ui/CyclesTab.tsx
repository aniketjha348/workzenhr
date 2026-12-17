"use client";

// Performance — Cycles overview tab, split from PerformancePage.tsx.
import { useQuery } from "@tanstack/react-query";
import { Award, CalendarDays, ClipboardCheck, Target, TrendingUp, UserRound, Users2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { GoalDTO, PerformanceReviewDTO } from "@/modules/performance/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Progress } from "@/components/ui/progress";
// ---------- Cycles overview ----------

interface PerformanceOverview {
  cycles: { cycleName: string; total: number; submitted: number; acknowledged: number }[];
  myGoals: GoalDTO[];
  myReviews: PerformanceReviewDTO[];
}

function CycleCard({ cycle: c }: { cycle: PerformanceOverview["cycles"][number] }) {
  const pct = c.total ? Math.round((c.submitted / c.total) * 100) : 0;
  return (
    <Card className="shadow-xs">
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

export function CyclesTab() {
  const overviewQ = useQuery({
    queryKey: ["performance-overview"],
    queryFn: () => api.get<PerformanceOverview>("/api/v1/tenant/performance/overview"),
  });

  if (overviewQ.error) return <InlineErrorMessage message={overviewQ.error.message} error={overviewQ.error} />;
  if (overviewQ.isLoading) return <KpiSkeleton count={3} />;
  const data = overviewQ.data;
  if (!data) return null;

  const totalReviews = data.cycles.reduce((s, c) => s + c.total, 0);
  const totalSubmitted = data.cycles.reduce((s, c) => s + c.submitted, 0);

  return (
    <div className="space-y-6">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard label="Active cycles" value={data.cycles.length} icon={ClipboardCheck} iconClassName="text-primary" />
        <StatCard label="Reviews total" value={totalReviews} icon={Users2} iconClassName="text-primary" />
        <StatCard label="Submitted" value={totalSubmitted} hint={`${totalReviews ? Math.round((totalSubmitted / totalReviews) * 100) : 0}% of all reviews`} icon={TrendingUp} iconClassName="text-primary" />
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

      <div className="grid gap-4 lg:grid-cols-2">
        <Card className="shadow-xs">
          <CardContent className="p-4">
            <div className="mb-3 flex items-center gap-2">
              <Target className="h-4 w-4 text-primary" />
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
        <Card className="shadow-xs">
          <CardContent className="p-4">
            <div className="mb-3 flex items-center gap-2">
              <Award className="h-4 w-4 text-primary" />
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
    </div>
  );
}
