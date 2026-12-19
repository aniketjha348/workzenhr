"use client";

// Performance — update-goal dialog, split from PerformancePage.tsx.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { statusLabel } from "@/shared/utils/format";
import type { GoalDTO } from "@/modules/performance/types";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { ALIGNMENT_LEVELS, ALIGNMENT_LEVEL_LABELS, GOAL_STATUSES } from "./performance-constants";
export function UpdateGoalDialog({ goal, onClose }: { goal: GoalDTO; onClose: () => void }) {
  const qc = useQueryClient();
  const [currentValue, setCurrentValue] = useState(String(goal.currentValue));
  const [status, setStatus] = useState(goal.status);
  const [weight, setWeight] = useState(String(goal.weight ?? 100));
  const [alignmentLevel, setAlignmentLevel] = useState(goal.alignmentLevel ?? "INDIVIDUAL");
  // Dirty baseline: the goal values as mounted (dialog mounts per goal).
  const [baseline] = useState(() => JSON.stringify({
    currentValue: String(goal.currentValue),
    status: goal.status,
    weight: String(goal.weight ?? 100),
    alignmentLevel: goal.alignmentLevel ?? "INDIVIDUAL",
  }));
  const dirty = JSON.stringify({ currentValue, status, weight, alignmentLevel }) !== baseline;
  const currentInvalid = currentValue.trim() !== "" && !(Number(currentValue) >= 0);
  const weightInvalid = weight.trim() !== "" && !(Number(weight) >= 1 && Number(weight) <= 100);

  const mutation = useMutation({
    mutationFn: () =>
      api.patch(`/api/v1/tenant/performance/goals/${goal.id}`, {
        currentValue: Number(currentValue),
        status,
        weight: Number(weight),
        alignmentLevel,
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-goals"] });
      await qc.invalidateQueries({ queryKey: ["performance-goals-tree"] });
      await qc.invalidateQueries({ queryKey: ["performance-overview"] });
      toast.success("Goal updated.");
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Guard: FormDialog's submitting guard blocks close while the update
  // mutation is pending. The success path calls onClose() directly.
  return (
    <FormDialog
      open
      onOpenChange={(o) => { if (!o) onClose(); }}
      title="Update goal"
      description={`${goal.title} · target ${goal.targetValue} ${goal.unit ?? ""} · currently ${goal.progress}%`}
      maxWidth="md"
      dirty={dirty}
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => {
        if (currentValue !== "" && Number(currentValue) >= 0 && !weightInvalid && weight.trim() !== "") mutation.mutate();
      }}
    >
        <div className="grid gap-3">
          <div className="space-y-1.5">
            <Label htmlFor="perf-update-current-value">Current value ({goal.metric})</Label>
            <Input id="perf-update-current-value" type="number" min={0} step="any" value={currentValue} aria-invalid={currentInvalid || undefined} aria-describedby="perf-update-current-value-hint" onChange={(e) => setCurrentValue(e.target.value)} />
            <p id="perf-update-current-value-hint" className={currentInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>Current value must be 0 or more.</p>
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
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="perf-update-weight">Weight (%)</Label>
              <Input id="perf-update-weight" type="number" min={1} max={100} value={weight} aria-invalid={weightInvalid || undefined}
                aria-describedby="perf-update-weight-hint" onChange={(e) => setWeight(e.target.value)} />
              <p id="perf-update-weight-hint" className={weightInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>Weight must be between 1 and 100.</p>
            </div>
            <div className="space-y-1.5">
              <Label id="perf-update-level-label">Alignment level</Label>
              <Select value={alignmentLevel} onValueChange={setAlignmentLevel}>
                <SelectTrigger aria-labelledby="perf-update-level-label"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {ALIGNMENT_LEVELS.map((level) => (
                    <SelectItem key={level} value={level}>{ALIGNMENT_LEVEL_LABELS[level]}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={currentValue === "" || !(Number(currentValue) >= 0) || weightInvalid}>
            Save update
          </FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
