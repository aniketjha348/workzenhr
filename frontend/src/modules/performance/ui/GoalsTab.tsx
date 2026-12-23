"use client";

// Performance — Goals tab + goal card, split from PerformancePage.tsx.
import { useMemo, useState } from "react";
import { useInfiniteQuery, useQuery, type UseQueryResult } from "@tanstack/react-query";
import { AlertTriangle, CheckCircle2, GitBranch, Plus, Target, TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { fmtDate } from "@/shared/utils/format";
import type { ListResponse } from "@/shared/types/common.types";
import type { GoalDTO, GoalNodeDTO } from "@/modules/performance/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MetricCard } from "@/components/shared/MetricCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";
import { ALIGNMENT_LEVEL_LABELS, recentQuarters } from "./performance-constants";
import {
  PERFORMANCE_GOALS_PAGE_SIZE,
  flattenPerformanceGoalPages,
  nextPerformanceGoalsPage,
} from "./performance-pagination";
import { UpdateGoalDialog } from "./UpdateGoalDialog";
import { CreateGoalDialog } from "./CreateGoalDialog";
// ---------- Goals ----------

export function GoalsTab() {
  const permissions = usePermissions();
  const session = useTenantSession();
  const canReadAll = hasPerm(permissions, "performance:read_all");
  const quarters = useMemo(() => recentQuarters(4), []);
  // PERF-03: quarter/scope/view are URL-backed so navigation keeps the filter.
  const [quarterParam, setQuarter] = useUrlString("quarter", "");
  const quarter = quarters.includes(quarterParam) ? quarterParam : quarters[0];
  const [scopeParam, setScope] = useUrlString("scope", "mine");
  const scope = scopeParam === "all" ? "all" : "mine";
  const [viewParam, setViewParam] = useUrlString("view", "list");
  const view: "list" | "tree" = viewParam === "tree" ? "tree" : "list";
  const [updateGoal, setUpdateGoal] = useState<GoalDTO | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const effectiveScope = scope === "all" && !canReadAll ? "mine" : scope;

  const goalsQ = useInfiniteQuery({
    queryKey: ["performance-goals", effectiveScope, quarter],
    queryFn: ({ pageParam }) =>
      api.get<ListResponse<GoalDTO>>(
        `/api/v1/tenant/performance/goals?scope=${effectiveScope}&quarter=${encodeURIComponent(quarter)}&page=${pageParam}&pageSize=${PERFORMANCE_GOALS_PAGE_SIZE}`
      ),
    initialPageParam: 1,
    getNextPageParam: nextPerformanceGoalsPage,
  });
  const treeQ = useQuery({
    queryKey: ["performance-goals-tree", quarter],
    queryFn: () =>
      api.get<GoalNodeDTO[]>(
        `/api/v1/tenant/performance/goals/tree?quarter=${encodeURIComponent(quarter)}`
      ),
    enabled: view === "tree",
  });
  const goals = flattenPerformanceGoalPages(goalsQ.data?.pages);
  const total = goalsQ.data?.pages[0]?.total ?? goals.length;
  const myEmployeeId = session?.user.employeeId ?? null;
  const canUpdate = (g: GoalDTO) => canReadAll || (!!myEmployeeId && g.employeeId === myEmployeeId);
  const avgProgress = goals.length > 0 ? Math.round(goals.reduce((s, g) => s + (Number(g.progress) || 0), 0) / goals.length) : 0;
  const completedGoals = goals.filter((g) => g.status === "COMPLETED").length;
  const atRiskGoals = goals.filter((g) => g.status === "AT_RISK" || g.status === "BEHIND").length;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          <Select value={quarter} onValueChange={setQuarter}>
            <SelectTrigger className="h-9 w-36 bg-card" aria-label="Quarter">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {quarters.map((q) => (
                <SelectItem key={q} value={q}>{q}</SelectItem>
              ))}
            </SelectContent>
          </Select>
          {canReadAll && (
            <Segmented
              options={[
                { value: "mine", label: "Mine" },
                { value: "all", label: "Everyone" },
              ]}
              value={effectiveScope}
              onChange={setScope}
            />
          )}
          <Segmented
            options={[
              { value: "list", label: "List" },
              { value: "tree", label: "Alignment tree" },
            ]}
            value={view}
            onChange={(v) => setViewParam(v === "tree" ? "tree" : "list")}
          />
        </div>
        <Button onClick={() => setCreateOpen(true)}>
          <Plus className="mr-1.5 h-4 w-4" /> New goal
        </Button>
      </div>

      {view === "list" && !goalsQ.isLoading && !goalsQ.error && goals.length > 0 && (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <MetricCard
            label={`Goals in ${quarter}`}
            value={total}
            icon={Target}
            iconColor="text-primary-strong"
            iconBgColor="bg-primary/10"
            description="Matches the current filters"
          />
          <MetricCard
            label="Avg. progress"
            value={`${avgProgress}%`}
            icon={TrendingUp}
            iconColor="text-info"
            iconBgColor="bg-info-subtle"
            description="Across listed goals"
          />
          <MetricCard
            label="Completed"
            value={completedGoals}
            icon={CheckCircle2}
            iconColor="text-success"
            iconBgColor="bg-success-subtle"
            description="Listed goals"
          />
          <MetricCard
            label="At risk or behind"
            value={atRiskGoals}
            icon={AlertTriangle}
            iconColor="text-warning-foreground dark:text-warning"
            iconBgColor="bg-warning-subtle"
            description="Needs attention"
          />
        </div>
      )}

      {view === "tree" ? (
        <GoalTree goalsLoading={goalsQ.isLoading} treeQ={treeQ} />
      ) : goalsQ.error ? (
        <InlineErrorMessage message={goalsQ.error.message} error={goalsQ.error} />
      ) : goalsQ.isLoading ? (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 6 }).map((_, i) => (
            <Skeleton key={i} className="h-48 w-full rounded-lg" />
          ))}
        </div>
      ) : goals.length === 0 ? (
        <EmptyState
          icon={Target}
          title={`No goals for ${quarter}`}
          description="Create a goal to start tracking progress this quarter."
          action={<Button onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" /> New goal</Button>}
        />
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {goals.map((g) => (
              <GoalCard key={g.id} goal={g} showOwner={effectiveScope === "all"} canUpdate={canUpdate(g)} onUpdate={() => setUpdateGoal(g)} />
            ))}
          </div>
          {goalsQ.hasNextPage && (
            <div className="flex justify-center">
              <Button
                variant="outline"
                onClick={() => void goalsQ.fetchNextPage()}
                disabled={goalsQ.isFetchingNextPage}
              >
                {goalsQ.isFetchingNextPage ? "Loading more…" : `Load more goals (${goals.length} of ${total})`}
              </Button>
            </div>
          )}
        </>
      )}

      {updateGoal && <UpdateGoalDialog goal={updateGoal} onClose={() => setUpdateGoal(null)} />}
      {/* Conditional-mount (Phase 1 dialog P1 fix): fresh form per open; the
          defaultQuarter=quarters[0] quirk is preserved (mount-time capture). */}
      {createOpen && (
        <CreateGoalDialog open onOpenChange={setCreateOpen} defaultQuarter={quarters[0]} canAssign={canReadAll} parentOptions={goals} />
      )}
    </div>
  );
}

function GoalTree({ goalsLoading, treeQ }: {
  goalsLoading: boolean;
  treeQ: UseQueryResult<GoalNodeDTO[]>;
}) {
  if (treeQ.error) return <InlineErrorMessage message={treeQ.error.message} error={treeQ.error} onRetry={() => void treeQ.refetch()} />;
  if (treeQ.isLoading || goalsLoading) return <Skeleton className="h-48 w-full rounded-lg" />;
  const roots = treeQ.data ?? [];
  if (roots.length === 0) {
    return (
      <EmptyState
        icon={GitBranch}
        title="No goals to align yet"
        description="Link goals with a parent goal to build the company → department → individual cascade."
      />
    );
  }
  return (
    <Card className="p-0 shadow-xs">
      <CardContent className="p-4">
        <ul className="space-y-2">
          {roots.map((node) => <GoalTreeNode key={node.goal.id} node={node} />)}
        </ul>
      </CardContent>
    </Card>
  );
}

function GoalTreeNode({ node }: { node: GoalNodeDTO }) {
  const goal = node.goal;
  return (
    <li>
      <div className="flex flex-wrap items-center gap-2 rounded-md border px-2.5 py-1.5">
        <Badge variant="outline" className="text-2xs">
          {ALIGNMENT_LEVEL_LABELS[goal.alignmentLevel ?? "INDIVIDUAL"] ?? goal.alignmentLevel}
        </Badge>
        <span className="text-sm font-medium">{goal.title}</span>
        <span className="text-xs text-muted-foreground">
          {goal.employeeName ?? goal.employeeId} · {goal.progress}% · weight {goal.weight ?? 100}%
        </span>
        <StatusBadge value={goal.status} />
      </div>
      {node.children.length > 0 && (
        <ul className="mt-2 space-y-2 border-l pl-3">
          {node.children.map((child) => <GoalTreeNode key={child.goal.id} node={child} />)}
        </ul>
      )}
    </li>
  );
}

function goalProgressColor(status: string): string {
  switch (status) {
    case "ON_TRACK":
      return "bg-success";
    case "AT_RISK":
      return "bg-warning";
    case "BEHIND":
      return "bg-danger";
    case "COMPLETED":
      return "bg-success";
    default:
      return "bg-primary";
  }
}

function GoalCard({
  goal,
  showOwner,
  canUpdate,
  onUpdate,
}: {
  goal: GoalDTO;
  showOwner: boolean;
  canUpdate: boolean;
  onUpdate: () => void;
}) {
  return (
    <Card className="flex flex-col p-0 shadow-xs">
      <CardContent className="flex flex-1 flex-col gap-3 p-4">
        <div className="flex items-start justify-between gap-2">
          <div className="min-w-0">
            <h3 className="truncate font-semibold">{goal.title}</h3>
            {showOwner && <p className="mt-0.5 text-xs text-muted-foreground">{goal.employeeName}</p>}
          </div>
          <StatusBadge value={goal.status} />
        </div>

        {goal.description && <p className="line-clamp-2 text-xs text-muted-foreground">{goal.description}</p>}

        <div>
          <div className="mb-1.5 flex items-center justify-between text-xs">
            <span className="text-muted-foreground">
              {goal.currentValue} / {goal.targetValue} {goal.unit ?? ""}
            </span>
            <span className="font-semibold tabular-nums">{goal.progress}%</span>
          </div>
          <div
            className="h-2.5 overflow-hidden rounded-full bg-muted"
            role="progressbar"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={Math.min(100, Math.max(0, goal.progress))}
            aria-label={`Progress on ${goal.title}`}
          >
            <div
              className={cn(goalProgressColor(goal.status), "h-full w-full origin-left rounded-full transition-transform duration-(--motion-duration-standard) motion-reduce:transition-none")}
              style={{ transform: `scaleX(${Math.min(100, Math.max(0, goal.progress)) / 100})` }}
            />
          </div>
          <p className="mt-1.5 text-xs text-muted-foreground">Metric: {goal.metric}</p>
        </div>

        <div className="mt-auto flex items-center justify-between border-t pt-3">
          <div className="flex flex-wrap gap-1.5">
            <Badge variant="outline" className="text-xs">{goal.quarter}</Badge>
            {goal.alignmentLevel && (
              <Badge variant="outline" className="text-xs">
                {ALIGNMENT_LEVEL_LABELS[goal.alignmentLevel] ?? goal.alignmentLevel}
              </Badge>
            )}
            {goal.weight != null && <Badge variant="outline" className="text-xs">Weight {goal.weight}%</Badge>}
            {goal.dueDate && <Badge variant="outline" className="text-xs">Due {fmtDate(goal.dueDate)}</Badge>}
          </div>
          {canUpdate && (
            <Button variant="outline" size="sm" onClick={onUpdate}>Update</Button>
          )}
        </div>
      </CardContent>
    </Card>
  );
}
