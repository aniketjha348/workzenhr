"use client";

import { useEffect, useRef, useState } from "react";
import {
  useMutation,
  useQuery,
  useQueryClient,
  type InfiniteData,
} from "@tanstack/react-query";
import { toast } from "sonner";
import {
  AlertTriangle,
  Building2,
  CalendarClock,
  Check,
  CheckCircle2,
  Clock,
  Download,
  Eye,
  MessageSquare,
  Pin,
  PinOff,
  Send,
  Trash2,
  Users,
  X,
} from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { daysUntil, fmtDate, timeAgo } from "@/shared/utils/format";
import type {
  AnnouncementCommentDTO,
  AnnouncementDTO,
  AnnouncementReactionDTO,
} from "@/modules/communications/types";
import type { ListResponse } from "@/shared/types/common.types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { MutButton } from "@/components/shared/MutButton";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Textarea } from "@/components/ui/textarea";
import { cn } from "@/shared/utils/cn";

// ---------- Feed card ----------

const REACTION_EMOJIS = ["👍", "🎉", "❤️"];

function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return "0 B";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function AnnouncementCard({ announcement: a, canManage }: { announcement: AnnouncementDTO; canManage: boolean }) {
  const qc = useQueryClient();
  const [expanded, setExpanded] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [commentsOpen, setCommentsOpen] = useState(false);
  const [commentDraft, setCommentDraft] = useState("");
  const readRequested = useRef(false);

  const patchCached = (updater: (row: AnnouncementDTO) => AnnouncementDTO) => {
    qc.setQueryData<InfiniteData<ListResponse<AnnouncementDTO>>>(["announcements"], (old) =>
      old
        ? {
            ...old,
            pages: old.pages.map((p) => ({
              ...p,
              rows: p.rows.map((r) => (r.id === a.id ? updater(r) : r)),
            })),
          }
        : old
    );
  };

  // Read receipt: once per mounted card when it has not been read yet. A
  // failure is not retried in a loop (the ref stays set) - the ack action still
  // records a read server-side.
  useEffect(() => {
    if (a.readByMe || readRequested.current) return;
    readRequested.current = true;
    api
      .post<{ readCount: number }>(`/api/v1/tenant/announcements/${a.id}/read`)
      .then((result) => patchCached((row) => ({ ...row, readByMe: true, readCount: result.readCount })))
      .catch(() => undefined);
  }, [a.id, a.readByMe]); // eslint-disable-line react-hooks/exhaustive-deps

  const deleteMutation = useMutation({
    mutationFn: () => api.del(`/api/v1/tenant/announcements/${a.id}`),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["announcements"] });
      toast.success("Announcement deleted.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const pinMutation = useMutation({
    mutationFn: (pinned: boolean) => api.patch(`/api/v1/tenant/announcements/${a.id}`, { pinned }),
    onSuccess: async (_result, pinned) => {
      // Refetch the feed — pinning changes the pinned-first ordering.
      await qc.invalidateQueries({ queryKey: ["announcements"] });
      toast.success(pinned ? "Announcement pinned to the top." : "Announcement unpinned.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const ackMutation = useMutation({
    mutationFn: () => api.post<{ ackCount: number }>(`/api/v1/tenant/announcements/${a.id}/ack`),
    onSuccess: (result) => {
      // Patch this row inside the cached pages (keeps the infinite feed state intact).
      patchCached((row) => ({
        ...row,
        ackedByMe: true,
        ackCount: result.ackCount,
        readByMe: true,
        readCount: Math.max(row.readCount ?? 0, result.ackCount),
      }));
      toast.success("Acknowledged — thanks for confirming.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const reactionMutation = useMutation({
    mutationFn: (emoji: string) =>
      api.post<{ reactions: AnnouncementReactionDTO[] }>(
        `/api/v1/tenant/announcements/${a.id}/reactions`,
        { emoji }
      ),
    onSuccess: (result) => patchCached((row) => ({ ...row, reactions: result.reactions })),
    onError: (err: Error) => toast.error(err.message),
  });

  const commentsQ = useQuery({
    queryKey: ["announcement-comments", a.id],
    queryFn: ({ signal }) =>
      api.get<{ comments: AnnouncementCommentDTO[] }>(
        `/api/v1/tenant/announcements/${a.id}/comments`,
        signal
      ),
    enabled: commentsOpen,
  });

  const addCommentMutation = useMutation({
    mutationFn: (body: string) =>
      api.post<AnnouncementCommentDTO>(`/api/v1/tenant/announcements/${a.id}/comments`, { body }),
    onSuccess: async () => {
      setCommentDraft("");
      await qc.invalidateQueries({ queryKey: ["announcement-comments", a.id] });
      patchCached((row) => ({ ...row, commentCount: (row.commentCount ?? 0) + 1 }));
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const moderateMutation = useMutation({
    mutationFn: ({ commentId, hidden }: { commentId: string; hidden: boolean }) =>
      api.patch<AnnouncementCommentDTO>(
        `/api/v1/tenant/announcements/${a.id}/comments/${commentId}`,
        { hidden }
      ),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["announcement-comments", a.id] });
      toast.success("Comment updated.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const isLong = a.body.length > 260;
  const expiresIn = daysUntil(a.expiresAt);
  const ackCount = a.ackCount ?? 0;
  const readCount = a.readCount ?? 0;
  // One stable clock read per mount (rendering must stay pure).
  const [mountedAt] = useState(() => Date.now());
  const scheduled = a.scheduledAt ? new Date(a.scheduledAt).getTime() > mountedAt : false;
  const reactions = a.reactions ?? [];
  const reactionByEmoji = new Map(reactions.map((r) => [r.emoji, r]));

  return (
    <>
      <Card className={cn("shadow-xs", a.pinned && "border-primary/40 bg-primary/5")}>
        <CardContent className="space-y-2.5 p-4 sm:p-5">
          <div className="flex items-start justify-between gap-3">
            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                {a.pinned && (
                  <Badge variant="outline" className="border-primary/30 bg-primary/10 text-primary">
                    <Pin className="mr-1 h-3 w-3" aria-hidden="true" /> Pinned
                  </Badge>
                )}
                {scheduled && (
                  <Badge variant="outline" className="border-warning/30 bg-warning-subtle text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
                    <Clock className="mr-1 h-3 w-3" aria-hidden="true" /> Scheduled
                  </Badge>
                )}
                {a.priority === "HIGH" && (
                  <Badge variant="outline" className="border-warning/30 bg-warning-subtle text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
                    High priority
                  </Badge>
                )}
                {a.priority === "URGENT" && (
                  <Badge variant="outline" className="border-danger/25 bg-danger-subtle text-danger dark:border-danger/25 dark:bg-danger-subtle dark:text-danger">
                    <AlertTriangle className="mr-1 h-3 w-3" aria-hidden="true" /> Urgent
                  </Badge>
                )}
                {a.audience === "DEPARTMENT" && (
                  <Badge variant="outline" className="text-xs">
                    <Building2 className="mr-1 h-3 w-3" aria-hidden="true" /> Department only
                  </Badge>
                )}
                {a.audience === "CUSTOM" && (
                  <Badge variant="outline" className="text-xs">
                    <Users className="mr-1 h-3 w-3" aria-hidden="true" />
                    {(a.audienceTargets ?? []).length || "Custom"} audience
                  </Badge>
                )}
              </div>
              <p className="font-semibold">{a.title}</p>
              <p className="text-xs text-muted-foreground">
                {a.publishedByName || a.publishedBy} · {timeAgo(a.publishedAt)}
                {a.expiresAt && ` · expires ${fmtDate(a.expiresAt)}`}
              </p>
            </div>
            {canManage && (
              <div className="flex shrink-0 items-center gap-1">
                <Button
                  variant="ghost"
                  size="icon"
                  className={cn("h-8 w-8 text-muted-foreground hover:text-foreground", a.pinned && "text-primary hover:text-primary")}
                  disabled={pinMutation.isPending}
                  onClick={() => pinMutation.mutate(!a.pinned)}
                  aria-label={a.pinned ? "Unpin announcement" : "Pin announcement to top"}
                >
                  {a.pinned ? <PinOff className="h-4 w-4" aria-hidden="true" /> : <Pin className="h-4 w-4" aria-hidden="true" />}
                </Button>
                <Button
                  variant="ghost"
                  size="icon"
                  className="h-8 w-8 text-muted-foreground hover:text-danger"
                  onClick={() => setConfirmDelete(true)}
                  aria-label="Delete announcement"
                >
                  <Trash2 className="h-4 w-4" aria-hidden="true" />
                </Button>
              </div>
            )}
          </div>

          <p className={`whitespace-pre-line text-sm ${expanded ? "" : "line-clamp-3"}`}>{a.body}</p>

          {(a.attachments ?? []).length > 0 && (
            <ul className="flex flex-wrap gap-1.5" aria-label="Attachments">
              {(a.attachments ?? []).map((attachment) => (
                <li key={attachment.id}>
                  <Button
                    variant="outline"
                    size="sm"
                    className="h-7 gap-1.5 px-2 text-xs"
                    onClick={() =>
                      void api.download(
                        `/api/v1/tenant/announcements/${a.id}/attachments/${attachment.id}`,
                        attachment.fileName
                      )
                    }
                  >
                    <Download className="h-3 w-3" aria-hidden="true" />
                    {attachment.fileName}
                    <span className="text-muted-foreground">({formatBytes(attachment.sizeBytes)})</span>
                  </Button>
                </li>
              ))}
            </ul>
          )}

          <div className="flex items-center justify-between">
            {isLong ? (
              <button type="button" aria-expanded={expanded} onClick={() => setExpanded((v) => !v)} className="text-xs font-medium text-primary hover:underline">
                {expanded ? "Show less" : "Show more"}
              </button>
            ) : (
              <span />
            )}
            {expiresIn != null && expiresIn <= 7 && (
              <span className="inline-flex items-center gap-1 text-xs text-warning dark:text-warning">
                <CalendarClock className="h-3 w-3" aria-hidden="true" />
                {expiresIn < 0 ? "Expired" : expiresIn === 0 ? "Expires today" : `Expires in ${expiresIn}d`}
              </span>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-1.5" aria-label="Reactions">
            {REACTION_EMOJIS.map((emoji) => {
              const summary = reactionByEmoji.get(emoji);
              return (
                <Button
                  key={emoji}
                  variant="outline"
                  size="sm"
                  className={cn("h-7 gap-1 px-2 text-xs", summary?.reactedByMe && "border-primary/40 bg-primary/10")}
                  aria-pressed={summary?.reactedByMe ?? false}
                  aria-label={`React ${emoji}${summary ? ` (${summary.count})` : ""}`}
                  disabled={reactionMutation.isPending}
                  onClick={() => reactionMutation.mutate(emoji)}
                >
                  <span aria-hidden="true">{emoji}</span>
                  {summary ? summary.count : ""}
                </Button>
              );
            })}
            <Button
              variant="ghost"
              size="sm"
              className="h-7 gap-1 px-2 text-xs text-muted-foreground"
              aria-expanded={commentsOpen}
              onClick={() => setCommentsOpen((v) => !v)}
            >
              <MessageSquare className="h-3.5 w-3.5" aria-hidden="true" />
              {a.commentCount ?? 0}
            </Button>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 border-t pt-2.5">
            {a.ackedByMe ? (
              <span className="inline-flex items-center gap-1.5 text-xs font-medium text-muted-foreground">
                <CheckCircle2 className="h-3.5 w-3.5 text-success dark:text-success" aria-hidden="true" /> Acknowledged
              </span>
            ) : (
              <MutButton variant="outline" size="sm" loading={ackMutation.isPending} onClick={() => ackMutation.mutate()}>
                <Check className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Acknowledge
              </MutButton>
            )}
            <span className="text-xs text-muted-foreground">
              {canManage ? (
                <>
                  <Eye className="mr-1 inline h-3 w-3" aria-hidden="true" />
                  {readCount} read · {ackCount === 1 ? "1 acknowledged" : `${ackCount} acknowledged`}
                </>
              ) : (
                ackCount === 1 ? "1 person acknowledged" : `${ackCount} people acknowledged`
              )}
            </span>
          </div>

          {commentsOpen && (
            <div className="space-y-2 border-t pt-2.5">
              {commentsQ.isLoading ? (
                <p className="text-xs text-muted-foreground">Loading comments…</p>
              ) : commentsQ.error ? (
                <p className="text-xs text-destructive">Could not load comments.</p>
              ) : (commentsQ.data?.comments ?? []).length === 0 ? (
                <p className="text-xs text-muted-foreground">No comments yet.</p>
              ) : (
                <ul className="space-y-1.5">
                  {(commentsQ.data?.comments ?? []).map((comment) => (
                    <li key={comment.id} className={cn("rounded-md border px-2.5 py-1.5", comment.hidden && "opacity-60")}>
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <p className="text-xs font-medium">
                            {comment.authorEmail}
                            <span className="ml-1.5 font-normal text-muted-foreground">{timeAgo(comment.createdAt)}</span>
                            {comment.hidden && <Badge variant="outline" className="ml-1.5 text-[10px]">Hidden</Badge>}
                          </p>
                          <p className="whitespace-pre-line text-sm">{comment.body}</p>
                        </div>
                        {(comment.mine || canManage) && (
                          <Button
                            variant="ghost"
                            size="icon"
                            className="h-7 w-7 shrink-0 text-muted-foreground"
                            onClick={() => moderateMutation.mutate({ commentId: comment.id, hidden: !comment.hidden })}
                            aria-label={comment.hidden ? "Restore comment" : "Hide comment"}
                            disabled={moderateMutation.isPending}
                          >
                            {comment.hidden ? <Check className="h-3.5 w-3.5" aria-hidden="true" /> : <X className="h-3.5 w-3.5" aria-hidden="true" />}
                          </Button>
                        )}
                      </div>
                    </li>
                  ))}
                </ul>
              )}
              <div className="space-y-1.5">
                <Textarea
                  value={commentDraft}
                  onChange={(e) => setCommentDraft(e.target.value)}
                  placeholder="Write a comment…"
                  aria-label="New comment"
                  rows={2}
                  maxLength={2000}
                />
                <div className="flex justify-end">
                  <MutButton
                    size="sm"
                    loading={addCommentMutation.isPending}
                    disabled={!commentDraft.trim()}
                    onClick={() => addCommentMutation.mutate(commentDraft.trim())}
                  >
                    <Send className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Comment
                  </MutButton>
                </div>
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      <ConfirmDialog
        open={confirmDelete}
        onOpenChange={setConfirmDelete}
        title="Delete announcement?"
        description={`"${a.title}" will be removed from the feed for everyone. This cannot be undone.`}
        confirmLabel="Delete"
        destructive
        onConfirm={async () => {
          await deleteMutation.mutateAsync();
        }}
      />
    </>
  );
}
