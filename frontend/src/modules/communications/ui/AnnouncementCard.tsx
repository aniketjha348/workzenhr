"use client";

import { useState } from "react";
import { useMutation, useQueryClient, type InfiniteData } from "@tanstack/react-query";
import { toast } from "sonner";
import { AlertTriangle, Building2, CalendarClock, Check, CheckCircle2, Pin, PinOff, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { daysUntil, fmtDate, timeAgo } from "@/shared/utils/format";
import type { AnnouncementDTO } from "@/modules/communications/types";
import type { ListResponse } from "@/shared/types/common.types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { MutButton } from "@/components/shared/MutButton";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/shared/utils/cn";

// ---------- Feed card ----------

export function AnnouncementCard({ announcement: a, canManage }: { announcement: AnnouncementDTO; canManage: boolean }) {
  const qc = useQueryClient();
  const [expanded, setExpanded] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);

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
      qc.setQueryData<InfiniteData<ListResponse<AnnouncementDTO>>>(["announcements"], (old) =>
        old
          ? {
              ...old,
              pages: old.pages.map((p) => ({
                ...p,
                rows: p.rows.map((r) => (r.id === a.id ? { ...r, ackedByMe: true, ackCount: result.ackCount } : r)),
              })),
            }
          : old
      );
      toast.success("Acknowledged — thanks for confirming.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const isLong = a.body.length > 260;
  const expiresIn = daysUntil(a.expiresAt);
  const ackCount = a.ackCount ?? 0;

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
              {ackCount === 1 ? "1 person acknowledged" : `${ackCount} people acknowledged`}
            </span>
          </div>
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
