"use client";

// Performance (issue #113) — a rater answers one pending 360 request.
// The question keys come from the cycle template so the payload matches the
// backend validation exactly.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { Feedback360DTO } from "@/modules/performance/types";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { FEEDBACK_RELATION_LABELS } from "./performance-constants";

export function SubmitFeedbackDialog({ request, onClose }: {
  request: Feedback360DTO;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const [ratings, setRatings] = useState<Record<string, string>>({});
  const [comment, setComment] = useState("");

  const mutation = useMutation({
    mutationFn: () => api.patch(`/api/v1/tenant/performance/feedback/${request.id}`, {
      ratings: Object.fromEntries(
        Object.entries(ratings).filter(([, value]) => value !== "").map(([key, value]) => [key, Number(value)])
      ),
      ...(comment.trim() ? { comment: comment.trim() } : {}),
    }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-my-feedback"] });
      await qc.invalidateQueries({ queryKey: ["performance-360-aggregate", request.participantId] });
      toast.success("Feedback submitted. Thank you!");
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const filled = Object.values(ratings).some((value) => value !== "");
  const valid = filled || comment.trim().length > 0;

  return (
    <FormDialog
      open
      onOpenChange={(o) => { if (!o) onClose(); }}
      title="360 feedback request"
      description={`Rate ${request.revieweeName ?? request.revieweeEmployeeId} as their ${(FEEDBACK_RELATION_LABELS[request.relation] ?? request.relation).toLowerCase()}. ${request.anonymous ? "Your response is anonymous." : "Your response is attributed."}`}
      maxWidth="md"
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => { if (valid) mutation.mutate(); }}
    >
      <div className="space-y-3">
        {request.questions.length === 0 ? (
          <p className="rounded-md bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
            This template has no rating questions; you can still leave a comment.
          </p>
        ) : (
          request.questions.map((question) => (
            <div key={question.key} className="space-y-1.5">
              <Label htmlFor={`feedback-rating-${question.key}`}>
                {question.label} (1 – {question.maxScore ?? 5})
              </Label>
              <Input
                id={`feedback-rating-${question.key}`}
                type="number"
                min={1}
                max={question.maxScore ?? 5}
                value={ratings[question.key] ?? ""}
                onChange={(e) => setRatings((rows) => ({ ...rows, [question.key]: e.target.value }))}
              />
            </div>
          ))
        )}
        <div className="space-y-1.5">
          <Label htmlFor="feedback-comment">Comment (optional)</Label>
          <Textarea id="feedback-comment" rows={3} value={comment} onChange={(e) => setComment(e.target.value)} />
        </div>
      </div>
      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!valid}>Submit feedback</FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}
