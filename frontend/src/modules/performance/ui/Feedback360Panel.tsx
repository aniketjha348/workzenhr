"use client";

// Performance (issue #113) — 360 feedback for one participant: invite
// multi-raters (peer/reportee/manager, anonymous by default) and read the
// threshold-gated aggregate. Anonymity is enforced by the backend: below the
// threshold only counts are shown and anonymous comments carry no author.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { MessagesSquare } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { CycleParticipantDTO, Feedback360AggregateDTO } from "@/modules/performance/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { FEEDBACK_RELATIONS, FEEDBACK_RELATION_LABELS } from "./performance-constants";

export function Feedback360Panel({ cycleId, participant, canManage, onClose }: {
  cycleId: string;
  participant: CycleParticipantDTO;
  canManage: boolean;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const session = useTenantSession();
  const myEmployeeId = session?.user.employeeId ?? null;
  const canInvite = canManage || (!!myEmployeeId && participant.reviewerId === myEmployeeId);
  const [raterId, setRaterId] = useState("");
  const [relation, setRelation] = useState("PEER");
  const [anonymous, setAnonymous] = useState(true);

  const aggregateQ = useQuery({
    queryKey: ["performance-360-aggregate", participant.id],
    queryFn: () => api.get<Feedback360AggregateDTO>(
      `/api/v1/tenant/performance/cycles/${cycleId}/participants/${participant.id}/feedback-aggregate`
    ),
  });
  const employeesQ = useEmployeeOptions({ status: "ACTIVE", enabled: canInvite });

  const invite = useMutation({
    mutationFn: () => api.post(
      `/api/v1/tenant/performance/cycles/${cycleId}/participants/${participant.id}/feedback-requests`,
      { raters: [{ raterEmployeeId: raterId, relation, anonymous }] }
    ),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-360-aggregate", participant.id] });
      toast.success("Rater invited.");
      setRaterId("");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const aggregate = aggregateQ.data;
  const employees = (employeesQ.data ?? []).filter((e) => e.id !== participant.employeeId);

  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <MessagesSquare className="h-4 w-4" /> 360 feedback · {participant.employeeName ?? participant.employeeId}
          </DialogTitle>
          <DialogDescription>
            Multi-rater feedback. Results stay hidden until at least 3 raters respond, so no single response is attributable.
          </DialogDescription>
        </DialogHeader>

        {canInvite && (
          <section className="space-y-2 rounded-lg border p-3">
            <p className="text-sm font-semibold">Invite a rater</p>
            <div className="grid gap-2 sm:grid-cols-[1fr_140px_auto_auto] sm:items-end">
              <div className="space-y-1">
                <Label id="perf-360-rater-label" className="text-xs">Rater</Label>
                <Select value={raterId || "none"} onValueChange={(v) => setRaterId(v === "none" ? "" : v)}>
                  <SelectTrigger aria-labelledby="perf-360-rater-label"><SelectValue placeholder="Select employee" /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value="none">Select employee</SelectItem>
                    {employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.name} · {e.employeeCode}</SelectItem>)}
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-1">
                <Label id="perf-360-relation-label" className="text-xs">Relation</Label>
                <Select value={relation} onValueChange={setRelation}>
                  <SelectTrigger aria-labelledby="perf-360-relation-label"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    {FEEDBACK_RELATIONS.map((r) => <SelectItem key={r} value={r}>{FEEDBACK_RELATION_LABELS[r]}</SelectItem>)}
                  </SelectContent>
                </Select>
              </div>
              <div className="flex items-center gap-2 pb-2">
                <Switch id="perf-360-anonymous" checked={anonymous} onCheckedChange={setAnonymous} />
                <Label htmlFor="perf-360-anonymous" className="text-xs">Anonymous</Label>
              </div>
              <Button type="button" size="sm" disabled={!raterId || invite.isPending} onClick={() => invite.mutate()}>
                Invite
              </Button>
            </div>
          </section>
        )}

        {aggregateQ.error ? (
          <InlineErrorMessage message={aggregateQ.error.message} error={aggregateQ.error} onRetry={() => void aggregateQ.refetch()} />
        ) : !aggregate ? (
          <p className="py-4 text-sm text-muted-foreground">Loading…</p>
        ) : !aggregate.aggregateVisible ? (
          <div className="space-y-1 rounded-lg border border-dashed p-4 text-sm">
            <p className="font-medium">Not enough responses to show results</p>
            <p className="text-muted-foreground">
              {aggregate.responseCount} of {aggregate.threshold} required responses received
              {aggregate.pendingCount > 0 ? ` · ${aggregate.pendingCount} rater(s) pending` : ""}.
            </p>
            {aggregate.note && <p className="text-xs text-muted-foreground">{aggregate.note}</p>}
          </div>
        ) : (
          <div className="space-y-3">
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant="secondary">{aggregate.responseCount} responses</Badge>
              {aggregate.pendingCount > 0 && <Badge variant="outline">{aggregate.pendingCount} pending</Badge>}
              {aggregate.averageRating != null && (
                <span className="text-sm">Average: <span className="font-semibold tabular-nums">{aggregate.averageRating.toFixed(2)} / 5</span></span>
              )}
            </div>
            {aggregate.byRelation.length > 0 && (
              <ul className="grid gap-2 sm:grid-cols-3">
                {aggregate.byRelation.map((relationRow) => (
                  <li key={relationRow.relation} className="rounded-md border p-2.5 text-sm">
                    <p className="text-xs text-muted-foreground">{FEEDBACK_RELATION_LABELS[relationRow.relation] ?? relationRow.relation} · {relationRow.count}</p>
                    <p className="font-semibold tabular-nums">{relationRow.averageRating?.toFixed(2) ?? "—"} / 5</p>
                  </li>
                ))}
              </ul>
            )}
            <div className="space-y-2">
              <p className="text-sm font-semibold">Comments</p>
              {aggregate.comments.length === 0 ? (
                <p className="text-xs text-muted-foreground">No comments submitted.</p>
              ) : (
                <ul className="space-y-1.5">
                  {aggregate.comments.map((comment, index) => (
                    <li key={index} className="rounded-md bg-muted/40 p-2.5 text-sm">
                      <p>{comment.comment}</p>
                      <p className="mt-1 text-2xs text-muted-foreground">
                        {comment.anonymous ? "Anonymous rater" : comment.authorName ?? "Named rater"}
                      </p>
                    </li>
                  ))}
                </ul>
              )}
            </div>
            {aggregate.note && <p className="text-xs text-muted-foreground">{aggregate.note}</p>}
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
