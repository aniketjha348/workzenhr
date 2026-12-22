"use client";

// Recruitment — Interviews tab + feedback dialog, split from
// RecruitmentPage.tsx.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { CalendarClock } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime, statusLabel } from "@/shared/utils/format";
import type { InterviewDTO } from "@/modules/recruitment/types";
import { DataTable } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { ExportButton, type ExportColumn } from "@/components/export/export-button";
import { MutButton } from "@/components/shared/MutButton";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { StarRating } from "@/modules/performance/ui/StarRating";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Textarea } from "@/components/ui/textarea";
import { INTERVIEW_OUTCOMES } from "./recruitment-constants";

const PAST_INTERVIEW_EXPORT_COLUMNS: readonly ExportColumn<InterviewDTO>[] = [
  { key: "candidateName", label: "Candidate" },
  { key: "jobTitle", label: "Opening" },
  { key: "round", label: "Round" },
  { key: "scheduledAt", label: "When", format: (v) => (typeof v === "string" ? fmtDateTime(v) : null) },
  { key: "interviewer", label: "Interviewer" },
  { key: "rating", label: "Rating" },
  { key: "outcome", label: "Outcome", format: (v) => (typeof v === "string" ? statusLabel(v) : null) },
];
// ---------- Interviews ----------

export function InterviewsTab({
  loading,
  error,
  interviews,
  total,
  hasMore,
  loadingMore,
  onLoadMore,
  canWrite,
  onFeedback,
  onRetry,
}: {
  loading?: boolean;
  error?: string;
  interviews: InterviewDTO[];
  total?: number;
  hasMore?: boolean;
  loadingMore?: boolean;
  onLoadMore?: () => void;
  canWrite: boolean;
  onFeedback: (interview: InterviewDTO) => void;
  onRetry?: () => void;
}) {
  const [now] = useState(() => Date.now());
  const upcoming = interviews
    .filter((i) => new Date(i.scheduledAt).getTime() >= now)
    .sort((a, b) => a.scheduledAt.localeCompare(b.scheduledAt));
  const past = interviews
    .filter((i) => new Date(i.scheduledAt).getTime() < now)
    .sort((a, b) => b.scheduledAt.localeCompare(a.scheduledAt));

  if (error) return <InlineErrorMessage message={error} onRetry={onRetry} />;

  return (
    <div className="space-y-4">
      <section className="space-y-3">
        <h2 className="text-sm font-semibold">Upcoming ({upcoming.length})</h2>
        {loading ? (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {Array.from({ length: 3 }).map((_, i) => (
              <Skeleton key={i} className="h-40 w-full rounded-lg" />
            ))}
          </div>
        ) : upcoming.length === 0 ? (
          <EmptyState
            icon={CalendarClock}
            title="No upcoming interviews"
            description="Schedule interviews from a candidate card in the pipeline."
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {upcoming.map((i) => (
              <Card key={i.id} className="p-0 shadow-xs">
                <CardContent className="space-y-2.5 p-4">
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-semibold">{i.candidateName}</p>
                      <p className="truncate text-xs text-muted-foreground">{i.jobTitle}</p>
                    </div>
                    <Badge variant="outline" className="text-xs">{statusLabel(i.mode)}</Badge>
                  </div>
                  <div className="space-y-1 text-xs text-muted-foreground">
                    <p className="font-medium text-foreground">{i.round}</p>
                    <p>{fmtDateTime(i.scheduledAt)}</p>
                    <p className="flex flex-wrap items-center gap-1">
                      Panel:
                      {i.interviewer.split(",").map((n) => n.trim()).filter(Boolean).map((n) => (
                        <Badge key={n} variant="secondary" className="text-xs">{n}</Badge>
                      ))}
                    </p>
                    {i.locationOrLink && (
                      <p className="truncate" title={i.locationOrLink}>
                        {i.locationOrLink}
                      </p>
                    )}
                  </div>
                  {canWrite && (
                    <Button variant="outline" size="sm" className="w-full" onClick={() => onFeedback(i)}>
                      Add feedback
                    </Button>
                  )}
                </CardContent>
              </Card>
            ))}
          </div>
        )}
      </section>

      <section className="space-y-3">
        <h2 className="text-sm font-semibold">Past ({past.length})</h2>
        {loading ? (
          <Skeleton className="h-48 w-full rounded-lg" />
        ) : (
          <DataTable
            columns={[
              { key: "candidate", header: "Candidate", render: (i) => <span className="font-medium">{i.candidateName}</span> },
              { key: "job", header: "Opening", render: (i) => i.jobTitle },
              { key: "round", header: "Round" },
              { key: "when", header: "When", render: (i) => fmtDateTime(i.scheduledAt) },
              { key: "interviewer", header: "Interviewer" },
              { key: "rating", header: "Rating", render: (i) => (i.rating ? <StarRating value={i.rating} /> : <span className="text-muted-foreground">—</span>) },
              { key: "outcome", header: "Outcome", render: (i) => <StatusBadge value={i.outcome} /> },
              ...(canWrite
                ? [
                    {
                      key: "actions",
                      header: "",
                      className: "w-32 text-right",
                      render: (i: InterviewDTO) => (
                        <Button variant="outline" size="sm" onClick={() => onFeedback(i)}>
                          {i.feedback || (i.outcome && i.outcome !== "PENDING") ? "Edit feedback" : "Add feedback"}
                        </Button>
                      ),
                    },
                  ]
                : []),
            ]}
            rows={past}
            loading={loading}
            rowKey={(i) => i.id}
            emptyTitle="No past interviews"
            emptyDescription="Completed interviews will be listed here with their outcome."
            compact
            exportSlot={
              // Client export of the interviews loaded so far (pages are
              // accumulated on demand, so the label states the real count).
              // Columns carry no candidate email; route is recruitment:read-gated.
              <ExportButton
                rows={past}
                columns={PAST_INTERVIEW_EXPORT_COLUMNS}
                filename="past-interviews.csv"
                formats={["csv", "excel"]}
                label={`Export (${past.length} loaded)`}
              />
            }
          />
        )}
      </section>

      {hasMore && (
        <div className="flex justify-center">
          <Button variant="outline" onClick={onLoadMore} disabled={loadingMore}>
            {loadingMore ? "Loading more…" : `Load more interviews (${interviews.length} of ${total ?? "?"})`}
          </Button>
        </div>
      )}
    </div>
  );
}

export function FeedbackDialog({
  interview,
  canWrite,
  onClose,
}: {
  interview: InterviewDTO;
  canWrite: boolean;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const [rating, setRating] = useState<number | null>(interview.rating);
  const [feedback, setFeedback] = useState(interview.feedback ?? "");
  const [outcome, setOutcome] = useState<string>(interview.outcome ?? "PENDING");

  const mutation = useMutation({
    mutationFn: () =>
      api.patch(`/api/v1/tenant/recruitment/interviews/${interview.id}`, {
        ...(rating ? { rating } : {}),
        ...(feedback.trim() ? { feedback: feedback.trim() } : {}),
        outcome,
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["recruitment-interviews"] });
      toast.success("Interview feedback saved.");
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Interview feedback</DialogTitle>
          <DialogDescription>
            {interview.candidateName} · {interview.round} · {fmtDateTime(interview.scheduledAt)}
          </DialogDescription>
        </DialogHeader>
        {!canWrite ? (
          <RestrictedState what="save interview feedback" />
        ) : (
          <>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label id="feedback-rating-label" className="text-xs text-muted-foreground">Rating</Label>
            <div role="group" aria-labelledby="feedback-rating-label">
              <StarRating value={rating} size="md" onChange={setRating} />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="feedback-text" className="text-xs text-muted-foreground">Feedback</Label>
            <Textarea
              id="feedback-text"
              value={feedback}
              onChange={(e) => setFeedback(e.target.value)}
              rows={4}
              placeholder="How did the candidate perform?"
            />
          </div>
          <div className="space-y-1.5">
            <Label id="feedback-outcome-label" className="text-xs text-muted-foreground">Outcome</Label>
            <Select value={outcome} onValueChange={setOutcome}>
              <SelectTrigger id="feedback-outcome" aria-labelledby="feedback-outcome-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {INTERVIEW_OUTCOMES.map((o) => (
                  <SelectItem key={o} value={o}>{statusLabel(o)}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>Cancel</Button>
          <MutButton loading={mutation.isPending} onClick={() => mutation.mutate()}>Save feedback</MutButton>
        </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
