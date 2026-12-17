"use client";

// Performance — Goals tab + goal card, split from PerformancePage.tsx.
import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Plus, Target } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { fmtDate } from "@/shared/utils/format";
import type { ListResponse } from "@/shared/types/common.types";
import type { GoalDTO } from "@/modules/performance/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";
import { recentQuarters } from "./performance-constants";
import { UpdateGoalDialog } from "./UpdateGoalDialog";
import { CreateGoalDialog } from "./CreateGoalDialog";
// ---------- Goals ----------

export function GoalsTab() {
  const permissions = usePermissions();
  const session = useTenantSession();
  const canReadAll = hasPerm(permissions, "performance:read_all");
  const quarters = useMemo(() => recentQuarters(4), []);
  const [quarter, setQuarter] = useState(quarters[0]);
  const [scope, setScope] = useState("mine");
  const [updateGoal, setUpdateGoal] = useState<GoalDTO | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const effectiveScope = scope === "all" && !canReadAll ? "mine" : scope;

  const goalsQ = useQuery({
    queryKey: ["performance-goals", effectiveScope, quarter],
    queryFn: () =>
      api.get<ListResponse<GoalDTO>>(
        `/api/v1/tenant/performance/goals?scope=${effectiveScope}&quarter=${encodeURIComponent(quarter)}&pageSize=100`
      ),
  });
  const goals = goalsQ.data?.rows ?? [];
  const myEmployeeId = session?.user.employeeId ?? null;
  const canUpdate = (g: GoalDTO) => canReadAll || (!!myEmployeeId && g.employeeId === myEmployeeId);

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
        </div>
        <Button onClick={() => setCreateOpen(true)}>
          <Plus className="mr-1.5 h-4 w-4" /> New goal
        </Button>
      </div>

      {goalsQ.error ? (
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
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {goals.map((g) => (
            <GoalCard key={g.id} goal={g} showOwner={effectiveScope === "all"} canUpdate={canUpdate(g)} onUpdate={() => setUpdateGoal(g)} />
          ))}
        </div>
      )}

      {updateGoal && <UpdateGoalDialog goal={updateGoal} onClose={() => setUpdateGoal(null)} />}
      {/* Conditional-mount (Phase 1 dialog P1 fix): fresh form per open; the
          defaultQuarter=quarters[0] quirk is preserved (mount-time capture). */}
      {createOpen && (
        <CreateGoalDialog open onOpenChange={setCreateOpen} defaultQuarter={quarters[0]} canAssign={canReadAll} />
      )}
    </div>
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
    <Card className="flex flex-col shadow-xs">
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
            <div className={cn(goalProgressColor(goal.status), "h-full rounded-full transition-[width] duration-200")} style={{ width: `${Math.min(100, Math.max(0, goal.progress))}%` }} />
          </div>
          <p className="mt-1.5 text-xs text-muted-foreground">Metric: {goal.metric}</p>
        </div>

        <div className="mt-auto flex items-center justify-between border-t pt-3">
          <div className="flex flex-wrap gap-1.5">
            <Badge variant="outline" className="text-xs">{goal.quarter}</Badge>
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
