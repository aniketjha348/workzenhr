"use client";

// Performance (issue #113) — cycle detail: stage stepper, stage-locked
// participant actions, HR advance, and entrances to calibration, 360
// feedback and hike recommendations.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ArrowRight, BarChart3, MessagesSquare, TrendingUp, UserRound } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import type { CycleParticipantDTO, ReviewCycleDetailDTO } from "@/modules/performance/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Progress } from "@/components/ui/progress";
import { cn } from "@/shared/utils/cn";
import { fmtDate } from "@/shared/utils/format";
import { CYCLE_STAGES, CYCLE_STAGE_LABELS, stageIndex } from "./performance-constants";
import { StageActionDialog } from "./StageActionDialog";
import { Feedback360Panel } from "./Feedback360Panel";
import { CalibrationPanel } from "./CalibrationPanel";
import { HikePanel } from "./HikePanel";

export function StageStepper({ stage }: { stage: string }) {
  const current = stageIndex(stage);
  return (
    <ol className="flex flex-wrap items-center gap-1.5" aria-label={`Cycle stage: ${CYCLE_STAGE_LABELS[stage] ?? stage}`}>
      {CYCLE_STAGES.map((s, index) => {
        const done = current >= 0 && index < current;
        const active = s === stage;
        return (
          <li key={s} className="flex items-center gap-1.5">
            <span
              aria-current={active ? "step" : undefined}
              className={cn(
                "rounded-full border px-2.5 py-1 text-2xs font-medium",
                active ? "border-primary bg-primary text-primary-foreground"
                  : done ? "border-primary/40 bg-primary/10 text-primary-strong"
                    : "text-muted-foreground"
              )}
            >
              {CYCLE_STAGE_LABELS[s]}
            </span>
            {index < CYCLE_STAGES.length - 1 && <span aria-hidden="true" className="h-px w-3 bg-border" />}
          </li>
        );
      })}
    </ol>
  );
}

function rating(value: number | null, label: string) {
  return value == null
    ? <span className="text-xs text-muted-foreground">{label}: not set</span>
    : <span className="text-xs"><span className="text-muted-foreground">{label}:</span> <span className="font-medium tabular-nums">{value.toFixed(1)}</span></span>;
}

export function CycleDetailDialog({ cycleId, onClose }: { cycleId: string; onClose: () => void }) {
  const qc = useQueryClient();
  const session = useTenantSession();
  const myEmployeeId = session?.user.employeeId ?? null;
  const detailQ = useQuery({
    queryKey: ["performance-cycle", cycleId],
    queryFn: () => api.get<ReviewCycleDetailDTO>(`/api/v1/tenant/performance/cycles/${cycleId}`),
  });
  const [action, setAction] = useState<{ participant: CycleParticipantDTO; action: string } | null>(null);
  const [feedbackFor, setFeedbackFor] = useState<CycleParticipantDTO | null>(null);
  const [calibrationOpen, setCalibrationOpen] = useState(false);
  const [hikesOpen, setHikesOpen] = useState(false);

  const advance = useMutation({
    mutationFn: () => api.post(`/api/v1/tenant/performance/cycles/${cycleId}/advance`),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-cycle", cycleId] });
      await qc.invalidateQueries({ queryKey: ["performance-cycles"] });
      toast.success("Cycle advanced to the next stage.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const detail = detailQ.data;
  const canManage = detail?.actions.canManage ?? false;

  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-4xl">
        <DialogHeader>
          <DialogTitle>{detail?.cycle.name ?? "Review cycle"}</DialogTitle>
          <DialogDescription>
            {detail ? (
              <span className="flex flex-wrap items-center gap-2">
                <StatusBadge value={detail.cycle.stage} />
                {detail.cycle.templateName && <span>{detail.cycle.templateName}</span>}
                <span>{fmtDate(detail.cycle.periodStart)} – {fmtDate(detail.cycle.periodEnd)}</span>
                <span>{detail.cycle.participants} participant(s)</span>
              </span>
            ) : "Loading cycle…"}
          </DialogDescription>
        </DialogHeader>

        {detailQ.error ? (
          <InlineErrorMessage message={detailQ.error.message} error={detailQ.error} onRetry={() => void detailQ.refetch()} />
        ) : !detail ? (
          <p className="py-6 text-sm text-muted-foreground">Loading…</p>
        ) : (
          <div className="space-y-5">
            <div className="space-y-2">
              <StageStepper stage={detail.cycle.stage} />
              <div className="flex items-center gap-3">
                <Progress value={detail.cycle.completionPct} aria-label={`Cycle completion: ${detail.cycle.completionPct}%`} className="h-2" />
                <span className="text-xs font-medium tabular-nums">{detail.cycle.completionPct}% complete</span>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2 rounded-lg border bg-muted/30 p-3">
              {canManage ? (
                <>
                  <Button size="sm" disabled={!detail.actions.canAdvance || advance.isPending}
                    onClick={() => advance.mutate()}>
                    <ArrowRight className="mr-1.5 h-4 w-4" />
                    Advance to {detail.actions.nextStage ? CYCLE_STAGE_LABELS[detail.actions.nextStage] : "next stage"}
                  </Button>
                  <Button size="sm" variant="outline" onClick={() => setCalibrationOpen(true)}>
                    <BarChart3 className="mr-1.5 h-4 w-4" /> Calibration / 9-box
                  </Button>
                  <Button size="sm" variant="outline" onClick={() => setHikesOpen(true)}>
                    <TrendingUp className="mr-1.5 h-4 w-4" /> Hike recommendations
                  </Button>
                </>
              ) : (
                <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                  <UserRound className="h-3.5 w-3.5" />
                  Your stage: <span className="font-medium text-foreground">{CYCLE_STAGE_LABELS[detail.cycle.myStage ?? ""] ?? detail.cycle.myStage ?? "Waiting"}</span>
                </p>
              )}
              {canManage && detail.actions.advanceBlockedReason && (
                <p className="text-xs text-muted-foreground">{detail.actions.advanceBlockedReason}</p>
              )}
            </div>

            <section className="space-y-2">
              <h3 className="text-sm font-semibold">Participants</h3>
              {detail.participants.length === 0 ? (
                <p className="rounded-lg border p-4 text-sm text-muted-foreground">
                  No participant rows are visible to you in this cycle.
                </p>
              ) : (
                <ul className="space-y-2">
                  {detail.participants.map((participant) => (
                    <li key={participant.id} className="rounded-lg border p-3">
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <div className="min-w-0">
                          <p className="truncate text-sm font-medium">{participant.employeeName ?? participant.employeeId}</p>
                          <p className="text-xs text-muted-foreground">
                            Reviewer: {participant.reviewerName ?? (participant.reviewerId ? participant.reviewerId : "Unassigned")}
                          </p>
                        </div>
                        <div className="flex flex-wrap items-center gap-1.5">
                          <Badge variant="outline" className="text-2xs">{CYCLE_STAGE_LABELS[participant.stage] ?? participant.stage}</Badge>
                          {participant.sharedAt && <Badge variant="secondary" className="text-2xs">Shared</Badge>}
                          {participant.acknowledgedAt && <Badge variant="secondary" className="text-2xs">Acknowledged</Badge>}
                        </div>
                      </div>
                      <div className="mt-2 flex flex-wrap gap-x-4 gap-y-1">
                        {rating(participant.selfRating, "Self")}
                        {rating(participant.managerRating, "Manager")}
                        {participant.calibratedRating != null && rating(participant.calibratedRating, "Calibrated")}
                        {participant.finalRating != null && rating(participant.finalRating, "Final")}
                      </div>
                      {participant.managerComment && (
                        <p className="mt-2 whitespace-pre-line rounded-md bg-muted/40 p-2 text-xs">{participant.managerComment}</p>
                      )}
                      <div className="mt-2 flex flex-wrap gap-1.5">
                        {participant.canSubmitSelf && (
                          <Button size="sm" variant="outline" onClick={() => setAction({ participant, action: "submit_self" })}>Self assessment</Button>
                        )}
                        {participant.canSubmitManager && (
                          <Button size="sm" variant="outline" onClick={() => setAction({ participant, action: "submit_manager" })}>Manager review</Button>
                        )}
                        {participant.canCalibrate && (
                          <Button size="sm" variant="outline" onClick={() => setAction({ participant, action: "calibrate" })}>Calibrate</Button>
                        )}
                        {participant.canShare && (
                          <Button size="sm" onClick={() => setAction({ participant, action: "share" })}>Share with employee</Button>
                        )}
                        {participant.canAcknowledge && (
                          <Button size="sm" onClick={() => setAction({ participant, action: "acknowledge" })}>Acknowledge</Button>
                        )}
                        {(canManage || (!!myEmployeeId && participant.reviewerId === myEmployeeId)) && (
                          <Button size="sm" variant="ghost" onClick={() => setFeedbackFor(participant)}>
                            <MessagesSquare className="mr-1.5 h-4 w-4" /> 360 feedback
                          </Button>
                        )}
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </div>
        )}

        {action && (
          <StageActionDialog
            cycleId={cycleId}
            participant={action.participant}
            action={action.action}
            onClose={() => setAction(null)}
          />
        )}
        {feedbackFor && (
          <Feedback360Panel
            cycleId={cycleId}
            participant={feedbackFor}
            canManage={canManage}
            onClose={() => setFeedbackFor(null)}
          />
        )}
        {calibrationOpen && (
          <CalibrationPanel cycleId={cycleId} onClose={() => setCalibrationOpen(false)} />
        )}
        {hikesOpen && (
          <HikePanel cycleId={cycleId} cycleName={detail?.cycle.name ?? "Review cycle"} onClose={() => setHikesOpen(false)} />
        )}
      </DialogContent>
    </Dialog>
  );
}
