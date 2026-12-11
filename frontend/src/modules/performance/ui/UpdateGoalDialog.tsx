"use client";

// Performance — update-goal dialog, split from PerformancePage.tsx.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { statusLabel } from "@/shared/utils/format";
import type { GoalDTO } from "@/modules/performance/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { GOAL_STATUSES } from "./performance-constants";
export function UpdateGoalDialog({ goal, onClose }: { goal: GoalDTO; onClose: () => void }) {
  const qc = useQueryClient();
  const [currentValue, setCurrentValue] = useState(String(goal.currentValue));
  const [status, setStatus] = useState(goal.status);

  const mutation = useMutation({
    mutationFn: () =>
      api.patch(`/api/v1/tenant/performance/goals/${goal.id}`, {
        currentValue: Number(currentValue),
        status,
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-goals"] });
      await qc.invalidateQueries({ queryKey: ["performance-overview"] });
      toast.success("Goal updated.");
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    // Guard: Esc/overlay/X cannot close while the update mutation is
    // pending. The success path calls onClose() directly (bypasses guard).
    <Dialog
      open
      onOpenChange={(open) => {
        if (!mutation.isPending && !open) onClose();
      }}
    >
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Update goal</DialogTitle>
          <DialogDescription>
            {goal.title} · target {goal.targetValue} {goal.unit ?? ""} · currently {goal.progress}%
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-3">
          <div className="space-y-1.5">
            <Label htmlFor="perf-update-current-value">Current value ({goal.metric})</Label>
            <Input id="perf-update-current-value" type="number" min={0} step="any" value={currentValue} onChange={(e) => setCurrentValue(e.target.value)} />
          </div>
          <div className="space-y-1.5">
            <Label id="perf-update-status-label">Status</Label>
            <Select value={status} onValueChange={setStatus}>
              <SelectTrigger id="perf-update-status" aria-labelledby="perf-update-status-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {GOAL_STATUSES.map((s) => (
                  <SelectItem key={s} value={s}>{statusLabel(s)}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" disabled={mutation.isPending} onClick={onClose}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={currentValue === ""} onClick={() => mutation.mutate()}>
            Save update
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
