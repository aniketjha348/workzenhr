"use client";

// Performance (issue #113) — PIP tracker tab: active plans with objective
// progress and the next check-in, plus create/update dialogs.
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { CalendarCheck2, CalendarClock, Plus, ShieldAlert, Target } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { fmtDate } from "@/shared/utils/format";
import type { PipDTO } from "@/modules/performance/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MetricCard } from "@/components/shared/MetricCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Progress } from "@/components/ui/progress";
import { PipDialog } from "./PipDialog";

export function PipsTab() {
  const permissions = usePermissions();
  const session = useTenantSession();
  const canManage = hasPerm(permissions, "performance:manage_cycles");
  const myEmployeeId = session?.user.employeeId ?? null;
  const canEdit = (pip: PipDTO) => canManage || (!!myEmployeeId && pip.managerEmployeeId === myEmployeeId);
  const pipsQ = useQuery({
    queryKey: ["performance-pips"],
    queryFn: () => api.get<PipDTO[]>("/api/v1/tenant/performance/pips"),
  });
  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<PipDTO | null>(null);

  if (pipsQ.error) return <InlineErrorMessage message={pipsQ.error.message} error={pipsQ.error} onRetry={() => void pipsQ.refetch()} />;
  const pips = pipsQ.data ?? [];
  const totalObjectives = pips.reduce((s, p) => s + p.objectives.length, 0);
  const metObjectives = pips.reduce((s, p) => s + p.objectives.filter((o) => o.status === "MET").length, 0);
  const totalCheckins = pips.reduce((s, p) => s + p.checkins.length, 0);
  const doneCheckins = pips.reduce((s, p) => s + p.checkins.filter((c) => c.status === "DONE").length, 0);
  const objectiveRate = totalObjectives > 0 ? Math.round((metObjectives / totalObjectives) * 100) : 0;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-muted-foreground">
          Performance improvement plans with objectives, check-ins and outcome states.
        </p>
        <Button onClick={() => setCreateOpen(true)}>
          <Plus className="mr-1.5 h-4 w-4" /> New PIP
        </Button>
      </div>

      {!pipsQ.isLoading && pips.length > 0 && (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <MetricCard
            label="Improvement plans"
            value={pips.length}
            icon={ShieldAlert}
            iconColor="text-warning-foreground dark:text-warning"
            iconBgColor="bg-warning-subtle"
            description="Tracked PIPs"
          />
          <MetricCard
            label="Objectives met"
            value={`${objectiveRate}%`}
            icon={Target}
            iconColor="text-primary-strong"
            iconBgColor="bg-primary/10"
            description={`${metObjectives} of ${totalObjectives} objectives`}
          />
          <MetricCard
            label="Check-ins done"
            value={`${doneCheckins} of ${totalCheckins}`}
            icon={CalendarCheck2}
            iconColor="text-success"
            iconBgColor="bg-success-subtle"
            description="Completed check-ins"
          />
          <MetricCard
            label="Upcoming check-ins"
            value={Math.max(0, totalCheckins - doneCheckins)}
            icon={CalendarClock}
            iconColor="text-info"
            iconBgColor="bg-info-subtle"
            description="Still pending"
          />
        </div>
      )}

      {pipsQ.isLoading ? (
        <p className="text-sm text-muted-foreground">Loading PIPs…</p>
      ) : pips.length === 0 ? (
        <EmptyState
          icon={ShieldAlert}
          title="No improvement plans"
          description="PIPs you own or manage will appear here."
          action={<Button onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" /> New PIP</Button>}
        />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {pips.map((pip) => {
            const met = pip.objectives.filter((o) => o.status === "MET").length;
            const done = pip.objectives.length === 0 ? 0 : Math.round((met / pip.objectives.length) * 100);
            const nextCheckin = pip.checkins
              .filter((c) => c.status === "PENDING")
              .sort((a, b) => a.date.localeCompare(b.date))[0];
            return (
              <Card key={pip.id} className="p-0 shadow-xs">
                <CardContent className="space-y-3 p-4">
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <h3 className="truncate font-semibold">{pip.title}</h3>
                      <p className="mt-0.5 text-xs text-muted-foreground">
                        {pip.employeeName ?? pip.employeeId}
                        {pip.managerName ? ` · manager ${pip.managerName}` : ""}
                      </p>
                    </div>
                    <StatusBadge value={pip.outcome} />
                  </div>
                  <div>
                    <div className="mb-1.5 flex items-center justify-between text-xs">
                      <span className="text-muted-foreground">Objectives met</span>
                      <span className="font-medium tabular-nums">{met}/{pip.objectives.length}</span>
                    </div>
                    <Progress value={done} aria-label={`PIP objectives met for ${pip.title}: ${met} of ${pip.objectives.length}`} className="h-2" />
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    <Badge variant="outline" className="text-xs">{fmtDate(pip.startDate)} – {fmtDate(pip.endDate)}</Badge>
                    {nextCheckin && (
                      <Badge variant="outline" className="text-xs">
                        <CalendarCheck2 className="mr-1 h-3 w-3" /> {fmtDate(nextCheckin.date)}
                      </Badge>
                    )}
                  </div>
                  <div className="flex items-center justify-between border-t pt-3">
                    <span className="text-xs text-muted-foreground">{pip.checkins.filter((c) => c.status === "DONE").length}/{pip.checkins.length} check-ins done</span>
                    <Button variant="outline" size="sm" onClick={() => setEditing(pip)}>
                      {canEdit(pip) ? "Update" : "View"}
                    </Button>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      {createOpen && <PipDialog open onOpenChange={setCreateOpen} pip={null} />}
      {editing && <PipDialog open onOpenChange={(o) => { if (!o) setEditing(null); }} pip={editing} readOnly={!canEdit(editing)} />}
    </div>
  );
}
