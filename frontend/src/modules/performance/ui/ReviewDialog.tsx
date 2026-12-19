"use client";

// Performance — review detail/edit dialog, split from
// PerformancePage.tsx.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { fmtDate } from "@/shared/utils/format";
import type { PerformanceReviewDTO } from "@/modules/performance/types";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { StarRating } from "./StarRating";
import { FormDialog } from "@/components/shared/FormDialog";
import {
  DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { RATING_CATEGORIES } from "./performance-constants";
export function ReviewDialog({ review, onClose }: { review: PerformanceReviewDTO; onClose: () => void }) {
  const qc = useQueryClient();
  const session = useTenantSession();
  const permissions = usePermissions();
  const myEmployeeId = session?.user.employeeId ?? null;

  const isReviewer = !!myEmployeeId && review.reviewerId === myEmployeeId;
  const isEmployee = !!myEmployeeId && review.employeeId === myEmployeeId;
  const canManage = hasPerm(permissions, "performance:manage_cycles");
  const editable = (isReviewer || canManage) && (review.status === "DRAFT" || review.status === "IN_PROGRESS");
  const canAcknowledge = isEmployee && review.status === "SUBMITTED";

  const [ratings, setRatings] = useState<Record<string, number>>(review.ratings ?? {});
  const [overall, setOverall] = useState(review.overallRating != null ? String(review.overallRating) : "");
  const [strengths, setStrengths] = useState(review.strengths ?? "");
  const [improvements, setImprovements] = useState(review.improvements ?? "");
  const [employeeComment, setEmployeeComment] = useState(review.employeeComment ?? "");
  // Dirty baseline for the discard guard: the review values as mounted
  // (this dialog mounts fresh per review).
  const [baseline] = useState(() => JSON.stringify({
    ratings: review.ratings ?? {},
    overall: review.overallRating != null ? String(review.overallRating) : "",
    strengths: review.strengths ?? "",
    improvements: review.improvements ?? "",
    employeeComment: review.employeeComment ?? "",
  }));
  const dirty =
    JSON.stringify({ ratings, overall, strengths, improvements, employeeComment }) !== baseline;

  const saveMutation = useMutation({
    mutationFn: (payload: Record<string, unknown>) =>
      api.patch(`/api/v1/tenant/performance/reviews/${review.id}`, payload),
    onSuccess: async (_data, vars) => {
      await qc.invalidateQueries({ queryKey: ["performance-reviews"] });
      await qc.invalidateQueries({ queryKey: ["performance-overview"] });
      if (vars.action === "submit") toast.success("Review submitted to the employee.");
      else if (vars.action === "acknowledge") toast.success("Review acknowledged.");
      else if (vars.employeeComment !== undefined) toast.success("Comment saved.");
      else toast.success("Review draft saved.");
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const overallTrimmed = overall.trim();
  const overallNumber = overallTrimmed === "" ? null : Number(overallTrimmed);
  const overallError =
    overallTrimmed !== "" &&
    (overallNumber === null || !Number.isFinite(overallNumber) || overallNumber < 1 || overallNumber > 5)
      ? "Overall rating must be between 1 and 5."
      : null;

  const draftPayload = () => ({
    ...(Object.keys(ratings).length ? { ratings } : {}),
    ...(overall.trim() ? { overallRating: Number(overall) } : {}),
    // An omitted key means "unchanged" to the backend, so a field that was
    // saved before and is now empty must be sent as an explicit empty string.
    ...(strengths.trim() ? { strengths: strengths.trim() } : review.strengths ? { strengths: "" } : {}),
    ...(improvements.trim() ? { improvements: improvements.trim() } : review.improvements ? { improvements: "" } : {}),
  });

  // Guard: FormDialog.Frame's submitting guard blocks close while a save is
  // pending. The success path calls onClose() directly (bypasses guard).
  return (
    <FormDialog.Frame
      open
      onOpenChange={(o) => { if (!o) onClose(); }}
      dirty={dirty}
      submitting={saveMutation.isPending}
      maxWidth="2xl"
    >
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2.5">
            <UserAvatar name={review.employeeName} />
            <div className="min-w-0">
              <p className="truncate">{review.employeeName} · {review.employeeCode}</p>
              <p className="text-xs font-normal text-muted-foreground">
                {review.cycleName} · {fmtDate(review.periodStart)} – {fmtDate(review.periodEnd)}
              </p>
            </div>
          </DialogTitle>
          <DialogDescription className="flex flex-wrap items-center gap-2">
            <StatusBadge value={review.status} />
            <span>Reviewer: {review.reviewerName ?? "Unassigned"}</span>
            {review.dueDate && <span>· Due {fmtDate(review.dueDate)}</span>}
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-5">
          <section className="space-y-2.5">
            <p className="text-sm font-semibold">Category ratings</p>
            {RATING_CATEGORIES.map((cat) => (
              <div key={cat.key} className="flex items-center justify-between gap-3 rounded-lg border px-3 py-2">
                <p className="text-sm">{cat.label}</p>
                {editable ? (
                  <StarRating
                    value={ratings[cat.key]}
                    size="md"
                    onChange={(v) => setRatings((r) => ({ ...r, [cat.key]: v }))}
                  />
                ) : ratings[cat.key] != null ? (
                  <StarRating value={ratings[cat.key]} />
                ) : (
                  <span className="text-xs text-muted-foreground">Not rated</span>
                )}
              </div>
            ))}
          </section>

          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="perf-review-overall">Overall rating (1 – 5)</Label>
              <Input
                id="perf-review-overall"
                type="number"
                min={1}
                max={5}
                step={0.1}
                value={overall}
                disabled={!editable}
                aria-invalid={overallError ? true : undefined}
                aria-describedby={overallError ? "perf-review-overall-hint" : undefined}
                onChange={(e) => setOverall(e.target.value)}
                placeholder="e.g. 4.2"
              />
              {overallError && (
                <p id="perf-review-overall-hint" className="text-xs text-danger dark:text-danger">{overallError}</p>
              )}
            </div>
            {review.overallRating != null && !editable && (
              <div className="flex items-end">
                <p className="text-sm text-muted-foreground">
                  Submitted rating: <span className="font-semibold text-foreground">{review.overallRating.toFixed(1)} / 5</span>
                </p>
              </div>
            )}
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="perf-review-strengths">Strengths</Label>
              <Textarea
                id="perf-review-strengths"
                value={strengths}
                onChange={(e) => setStrengths(e.target.value)}
                disabled={!editable}
                rows={3}
                placeholder="What went well this period…"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="perf-review-improvements">Areas to improve</Label>
              <Textarea
                id="perf-review-improvements"
                value={improvements}
                onChange={(e) => setImprovements(e.target.value)}
                disabled={!editable}
                rows={3}
                placeholder="Where to focus next…"
              />
            </div>
          </div>

          <section className="space-y-2.5 rounded-lg border bg-muted/30 p-3">
            <p className="text-sm font-semibold">Employee comment</p>
            {review.employeeComment && (
              <p className="whitespace-pre-line rounded-md border bg-background p-3 text-sm">{review.employeeComment}</p>
            )}
            {isEmployee && review.status === "SUBMITTED" && (
              <Textarea
                aria-label="Employee comment"
                value={employeeComment}
                onChange={(e) => setEmployeeComment(e.target.value)}
                rows={2}
                placeholder="Add a comment about this review…"
              />
            )}
            <div className="flex flex-wrap items-center justify-between gap-2">
              <p className="text-xs text-muted-foreground">
                {review.acknowledgedAt
                  ? `Acknowledged ${fmtDate(review.acknowledgedAt)}`
                  : review.submittedAt
                    ? `Submitted ${fmtDate(review.submittedAt)}`
                    : "Awaiting reviewer submission."}
              </p>
              <div className="flex gap-2">
                {isEmployee && review.status === "SUBMITTED" && employeeComment.trim() !== (review.employeeComment ?? "") && (
                  <MutButton
                    variant="outline"
                    size="sm"
                    loading={saveMutation.isPending}
                    onClick={() => saveMutation.mutate({ employeeComment: employeeComment.trim() })}
                  >
                    Save comment
                  </MutButton>
                )}
                {canAcknowledge && (
                  <MutButton
                    size="sm"
                    loading={saveMutation.isPending}
                    onClick={() => saveMutation.mutate({ action: "acknowledge" })}
                  >
                    Acknowledge review
                  </MutButton>
                )}
              </div>
            </div>
          </section>
        </div>

        {editable && (
          <DialogFooter>
            <FormDialog.Cancel>Close</FormDialog.Cancel>
            <MutButton
              variant="outline"
              loading={saveMutation.isPending}
              disabled={!!overallError}
              onClick={() => saveMutation.mutate(draftPayload())}
            >
              Save draft
            </MutButton>
            <MutButton
              loading={saveMutation.isPending}
              disabled={!!overallError}
              onClick={() => saveMutation.mutate({ ...draftPayload(), action: "submit" })}
            >
              Submit review
            </MutButton>
          </DialogFooter>
        )}
    </FormDialog.Frame>
  );
}
