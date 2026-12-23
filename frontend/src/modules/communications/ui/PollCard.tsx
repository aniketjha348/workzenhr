"use client";

// Polls — feed card: ballot vs results, manager close/reopen/delete
// controls, and the pure-CSS result bars (pattern from growth/bars.tsx
// HBarList). Split from `polls-bits.tsx` per plan §6 (Wave 4).
import { useEffect, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import {
  Building2, CalendarClock, Check, EyeOff, Lock, RotateCcw, Trash2, Vote,
} from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { timeAgo, fmtDateTime } from "@/shared/utils/format";
import type { PollDTO } from "@/modules/communications/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/shared/utils/cn";

const CLOSED_STYLE = "bg-neutral-subtle text-muted-foreground border-border dark:bg-neutral-subtle dark:text-muted-foreground dark:border-border";

/** "Closes in 2d" / "Closes in 5h" / "Closes in 20m" style countdown label. */
function closesInLabel(closesAt: string, nowMs: number): string {
  const ms = new Date(closesAt).getTime() - nowMs;
  if (ms <= 0) return "Ended";
  const days = Math.ceil(ms / 86400000);
  const hours = Math.ceil(ms / 3600000);
  const mins = Math.ceil(ms / 60000);
  if (days >= 1) return `Closes in ${days}d`;
  if (hours >= 1) return `Closes in ${hours}h`;
  if (mins >= 1) return `Closes in ${mins}m`;
  return "Closing soon";
}

// ---------- Feed card ----------

export function PollCard({ poll, canManage }: { poll: PollDTO; canManage: boolean }) {
  const qc = useQueryClient();
  const [changing, setChanging] = useState(false);
  const [selected, setSelected] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 30_000);
    return () => clearInterval(timer);
  }, []);

  const ended = Boolean(poll.closesAt && new Date(poll.closesAt).getTime() <= now);
  const isOpen = poll.status === "OPEN" && !ended;
  const voted = Boolean(poll.myVoteOptionId);
  const showBallot = isOpen && (!voted || changing);

  const voteMutation = useMutation({
    mutationFn: (optionId: string) =>
      api.post<{ poll: PollDTO }>(`/api/v1/tenant/polls/${poll.id}/vote`, { optionId }),
    onSuccess: async (result) => {
      setChanging(false);
      setSelected(null);
      // Patch this row in the cached list — keeps the feed state intact.
      qc.setQueryData<{ polls: PollDTO[] }>(["polls"], (old) =>
        old ? { polls: old.polls.map((p) => (p.id === result.poll.id ? result.poll : p)) } : old
      );
      toast.success(voted ? "Vote updated." : "Vote recorded.", {
        description: "You can change it any time while the poll stays open.",
      });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const statusMutation = useMutation({
    mutationFn: (action: "close" | "reopen") =>
      api.patch(`/api/v1/tenant/polls/${poll.id}`, { action }),
    onSuccess: async (_result, action) => {
      await qc.invalidateQueries({ queryKey: ["polls"] });
      toast.success(action === "close" ? "Poll closed." : "Poll reopened.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const deleteMutation = useMutation({
    mutationFn: () => api.del(`/api/v1/tenant/polls/${poll.id}`),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["polls"] });
      toast.success("Poll deleted.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <>
      <Card className="p-0 shadow-xs">
        <CardContent className="space-y-3 p-4 sm:p-5">
          <div className="flex items-start justify-between gap-3">
            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge value={poll.status === "OPEN" && ended ? "ENDED" : poll.status} />
                <Badge variant="outline" className="text-xs">
                  <Building2 className="mr-1 h-3 w-3" aria-hidden="true" />
                  {poll.audience === "ALL"
                    ? "Everyone"
                    : poll.audience === "CUSTOM"
                      ? `Custom audience${poll.audienceTargets?.length ? ` (${poll.audienceTargets.length})` : ""}`
                      : poll.departmentName ?? "Department"}
                </Badge>
                {poll.anonymous && (
                  <Badge variant="outline" className="text-xs" title="Responses are never linked to a person">
                    <EyeOff className="mr-1 h-3 w-3" aria-hidden="true" /> Anonymous
                  </Badge>
                )}
                {poll.status === "OPEN" && poll.closesAt && (
                  <Badge
                    variant="outline"
                    className={cn(
                      "text-xs",
                      ended
                        ? CLOSED_STYLE
                        : "border-warning/30 bg-warning-subtle text-warning-foreground dark:text-warning"
                    )}
                    title={fmtDateTime(poll.closesAt)}
                  >
                    <CalendarClock className="mr-1 h-3 w-3" aria-hidden="true" />
                    {closesInLabel(poll.closesAt, now)}
                  </Badge>
                )}
              </div>
              <p className="font-medium">{poll.question}</p>
              {poll.description && (
                <p className="whitespace-pre-line text-sm text-muted-foreground">{poll.description}</p>
              )}
              <p className="text-xs text-muted-foreground">
                by {poll.createdByEmail} · {timeAgo(poll.createdAt)}
              </p>
            </div>
            {canManage && (
              <div className="flex shrink-0 items-center gap-1">
                {poll.status === "OPEN" ? (
                  <Button
                    variant="ghost"
                    size="icon"
                    className="h-8 w-8 text-muted-foreground hover:text-foreground"
                    disabled={statusMutation.isPending}
                    onClick={() => statusMutation.mutate("close")}
                    aria-label="Close poll"
                    title="Close poll"
                  >
                    <Lock className="h-4 w-4" aria-hidden="true" />
                  </Button>
                ) : (
                  <Button
                    variant="ghost"
                    size="icon"
                    className="h-8 w-8 text-muted-foreground hover:text-foreground"
                    disabled={statusMutation.isPending}
                    onClick={() => statusMutation.mutate("reopen")}
                    aria-label="Reopen poll"
                    title="Reopen poll"
                  >
                    <RotateCcw className="h-4 w-4" aria-hidden="true" />
                  </Button>
                )}
                <Button
                  variant="ghost"
                  size="icon"
                  className="h-8 w-8 text-muted-foreground hover:text-danger"
                  onClick={() => setConfirmDelete(true)}
                  aria-label="Delete poll"
                  title="Delete poll"
                >
                  <Trash2 className="h-4 w-4" aria-hidden="true" />
                </Button>
              </div>
            )}
          </div>

          {showBallot ? (
            <div className="space-y-2.5">
              {poll.options.map((o) => (
                <button
                  key={o.id}
                  type="button"
                  onClick={() => setSelected(o.id)}
                  aria-pressed={selected === o.id}
                  className={cn(
                    "flex w-full items-center gap-3 rounded-lg border px-3 py-2.5 text-left text-sm transition-colors",
                    selected === o.id
                      ? "border-primary bg-primary/5 font-medium text-primary-strong"
                      : "border-border bg-card hover:bg-muted/50"
                  )}
                >
                  <span
                    className={cn(
                      "flex h-4 w-4 shrink-0 items-center justify-center rounded-full border",
                      selected === o.id ? "border-primary" : "border-muted-foreground/40"
                    )}
                  >
                    {selected === o.id && <span className="h-2 w-2 rounded-full bg-primary" />}
                  </span>
                  <span className="min-w-0 flex-1">{o.label}</span>
                </button>
              ))}
              <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
                <span className="text-xs text-muted-foreground">
                  {voted
                    ? "Pick a different option to change your vote."
                    : poll.anonymous
                      ? "Responses are anonymous."
                      : "You can change your vote while the poll is open."}
                </span>
                <MutButton
                  size="sm"
                  loading={voteMutation.isPending}
                  disabled={!selected}
                  onClick={() => selected && voteMutation.mutate(selected)}
                >
                  <Vote className="mr-1.5 h-3.5 w-3.5" /> {voted ? "Update vote" : "Submit vote"}
                </MutButton>
              </div>
            </div>
          ) : (
            <div className="space-y-3">
              <PollResults poll={poll} />
              <div className="flex flex-wrap items-center justify-between gap-2 border-t pt-2.5">
                <span className="text-xs text-muted-foreground">
                  {poll.totalVotes === 0 ? "No votes yet" : `${poll.totalVotes} vote${poll.totalVotes === 1 ? "" : "s"}`}
                  {poll.anonymous ? " · responses anonymous" : ""}
                </span>
                {isOpen && voted && (
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => {
                      setSelected(poll.myVoteOptionId);
                      setChanging(true);
                    }}
                  >
                    Change vote
                  </Button>
                )}
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      <ConfirmDialog
        open={confirmDelete}
        onOpenChange={setConfirmDelete}
        title="Delete poll?"
        description={`"${poll.question}" and all ${poll.totalVotes} vote${poll.totalVotes === 1 ? "" : "s"} will be removed for everyone. This cannot be undone.`}
        confirmLabel="Delete"
        destructive
        onConfirm={async () => {
          await deleteMutation.mutateAsync();
        }}
      />
    </>
  );
}

// ---------- Result bars (pure CSS, pattern from growth/bars.tsx) ----------

function PollResults({ poll }: { poll: PollDTO }) {
  const total = Math.max(1, poll.totalVotes);
  return (
    <div className="space-y-2.5">
      {poll.options.map((o) => {
        const pct = Math.round((o.votes / total) * 100);
        const mine = poll.myVoteOptionId === o.id;
        return (
          <div key={o.id} className="space-y-1">
            <div className="flex items-center justify-between gap-2">
              <span className={cn("flex min-w-0 items-center gap-1.5 text-sm", mine ? "font-medium" : "text-foreground/90")}>
                <span className="truncate">{o.label}</span>
                {mine && (
                  <Badge variant="outline" className="shrink-0 border-primary/30 bg-primary/10 text-primary-strong">
                    <Check className="h-3 w-3" /> Your vote
                  </Badge>
                )}
              </span>
              <span className="shrink-0 text-xs tabular-nums text-muted-foreground">
                {o.votes} · {pct}%
              </span>
            </div>
            <div className="h-2.5 overflow-hidden rounded-full bg-muted">
              <div
                className={cn("h-full w-full origin-left rounded-full transition-transform duration-(--motion-duration-standard) motion-reduce:transition-none", mine ? "bg-primary" : "bg-primary/55")}
                style={{ transform: `scaleX(${pct / 100})` }}
              />
            </div>
          </div>
        );
      })}
    </div>
  );
}
