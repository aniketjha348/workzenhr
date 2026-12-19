"use client";

// Performance (issue #113) — stage-locked wizard action form. One dialog
// drives every participant action (submit_self / submit_manager /
// calibrate / share / acknowledge); which action is allowed is decided by
// the backend and surfaced as the participant's can* flags.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { CycleParticipantDTO } from "@/modules/performance/types";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";

const TITLES: Record<string, { title: string; description: string; submit: string }> = {
  submit_self: {
    title: "Self assessment",
    description: "Rate your own performance for this cycle. Your manager cannot see this until they open their review.",
    submit: "Submit self assessment",
  },
  submit_manager: {
    title: "Manager review",
    description: "Rate this employee's performance. The employee sees the final rating only after you share it.",
    submit: "Save manager review",
  },
  calibrate: {
    title: "Calibrate rating",
    description: "Adjust the rating and set the potential rating used by the 9-box.",
    submit: "Save calibration",
  },
  share: {
    title: "Share review",
    description: "The employee will see the final rating and can acknowledge it in the next stage.",
    submit: "Share review",
  },
  acknowledge: {
    title: "Acknowledge review",
    description: "Confirm you have read the shared review. You can add a comment in the review dialog first.",
    submit: "Acknowledge",
  },
};

export function StageActionDialog({ cycleId, participant, action, onClose }: {
  cycleId: string;
  participant: CycleParticipantDTO;
  action: string;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const meta = TITLES[action] ?? { title: "Cycle action", description: "", submit: "Save" };
  const initialRating =
    action === "submit_self" ? participant.selfRating
      : action === "submit_manager" ? participant.managerRating
        : action === "calibrate" ? participant.calibratedRating
          : null;
  const [rating, setRating] = useState(initialRating == null ? "" : String(initialRating));
  const [comment, setComment] = useState(
    action === "submit_self" ? participant.selfComment ?? ""
      : action === "submit_manager" ? participant.managerComment ?? ""
        : ""
  );
  const [potential, setPotential] = useState(participant.potentialRating == null ? "2" : String(participant.potentialRating));

  const mutation = useMutation({
    mutationFn: () => api.patch(`/api/v1/tenant/performance/cycles/${cycleId}/stage`, {
      action,
      participantId: participant.id,
      ...(rating !== "" ? { rating: Number(rating) } : {}),
      ...(comment.trim() ? { comment: comment.trim() } : {}),
      ...(action === "calibrate" ? { potentialRating: Number(potential) } : {}),
    }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-cycle", cycleId] });
      await qc.invalidateQueries({ queryKey: ["performance-cycles"] });
      toast.success("Cycle updated.");
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const needsRating = action === "submit_self" || action === "submit_manager" || action === "calibrate";
  const ratingInvalid = rating !== "" && !(Number(rating) >= 1 && Number(rating) <= 5);
  const valid = !needsRating || (rating !== "" && !ratingInvalid);

  return (
    <FormDialog
      open
      onOpenChange={(o) => { if (!o) onClose(); }}
      title={meta.title}
      description={meta.description}
      maxWidth="md"
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => { if (valid) mutation.mutate(); }}
    >
      <div className="space-y-3">
        <p className="rounded-md bg-muted/40 px-3 py-2 text-sm">
          {participant.employeeName ?? participant.employeeId}
          {participant.reviewerName ? <span className="text-muted-foreground"> · reviewer {participant.reviewerName}</span> : null}
        </p>
        {needsRating && (
          <div className="space-y-1.5">
            <Label htmlFor="perf-stage-rating">Rating (1 – 5)</Label>
            <Input
              id="perf-stage-rating"
              type="number"
              min={1}
              max={5}
              step={0.1}
              value={rating}
              aria-invalid={ratingInvalid || undefined}
              aria-describedby="perf-stage-rating-hint"
              onChange={(e) => setRating(e.target.value)}
            />
            <p id="perf-stage-rating-hint" className={ratingInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>
              Rating must be between 1 and 5.
            </p>
          </div>
        )}
        {(action === "submit_self" || action === "submit_manager") && (
          <div className="space-y-1.5">
            <Label htmlFor="perf-stage-comment">Comment (optional)</Label>
            <Textarea id="perf-stage-comment" rows={3} value={comment} onChange={(e) => setComment(e.target.value)} />
          </div>
        )}
        {action === "calibrate" && (
          <div className="space-y-1.5">
            <Label id="perf-stage-potential-label">Potential (9-box)</Label>
            <Select value={potential} onValueChange={setPotential}>
              <SelectTrigger aria-labelledby="perf-stage-potential-label"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="1">1 · Low</SelectItem>
                <SelectItem value="2">2 · Medium</SelectItem>
                <SelectItem value="3">3 · High</SelectItem>
              </SelectContent>
            </Select>
          </div>
        )}
        {action === "share" && (
          <p className="text-sm text-muted-foreground">
            Final rating: <span className="font-semibold text-foreground">{participant.finalRating?.toFixed(1) ?? "not set"}</span>
          </p>
        )}
      </div>
      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!valid}>{meta.submit}</FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}
