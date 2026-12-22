"use client";

// WorkZen HR — Engagement home feed (#117): employee social posts with
// reactions, pinned announcements and configurable birthday/anniversary
// greeting cards in one tenant-scoped surface.

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { CalendarDays, Gift, MessageSquare, MessagesSquare, Pin, Send, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import type {
  AnnouncementReactionDTO,
  FeedPostDTO,
  FeedResponse,
} from "@/modules/communications/types";
import { timeAgo } from "@/shared/utils/format";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { cn } from "@/shared/utils/cn";

const REACTION_EMOJIS = ["👍", "🎉", "❤️"];

export default function FeedPage() {
  const permissions = usePermissions();
  const canRead = hasPerm(permissions, "announcements:read");
  if (!canRead) {
    return (
      <>
        <PageHeader icon={MessagesSquare} animate title="Team feed" description="Team updates, celebrations and posts." />
        <RestrictedState what="view the team feed" />
      </>
    );
  }
  return <FeedModule />;
}

function FeedModule() {
  const session = useTenantSession();
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "announcements:write");
  const qc = useQueryClient();
  const [draft, setDraft] = useState("");
  const [deleteTarget, setDeleteTarget] = useState<FeedPostDTO | null>(null);

  const feedQ = useQuery({
    queryKey: ["feed"],
    queryFn: ({ signal }) =>
      api.get<FeedResponse>("/api/v1/tenant/feed?page=1&pageSize=20", signal),
  });

  const feed = feedQ.data;

  const postMutation = useMutation({
    mutationFn: (body: string) => api.post<FeedPostDTO>("/api/v1/tenant/feed/posts", { body }),
    onSuccess: async () => {
      setDraft("");
      await qc.invalidateQueries({ queryKey: ["feed"] });
      toast.success("Posted to the team feed.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const reactionMutation = useMutation({
    mutationFn: ({ postId, emoji }: { postId: string; emoji: string }) =>
      api.post<FeedPostDTO>(`/api/v1/tenant/feed/posts/${postId}/reactions`, { emoji }),
    onSuccess: (updated) => {
      qc.setQueryData<FeedResponse>(["feed"], (old) =>
        old ? { ...old, posts: old.posts.map((p) => (p.id === updated.id ? updated : p)) } : old
      );
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const deleteMutation = useMutation({
    mutationFn: (postId: string) => api.del(`/api/v1/tenant/feed/posts/${postId}`),
    onSuccess: async () => {
      setDeleteTarget(null);
      await qc.invalidateQueries({ queryKey: ["feed"] });
      toast.success("Post deleted.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const settingsMutation = useMutation({
    mutationFn: (greetingsEnabled: boolean) =>
      api.patch<{ greetingsEnabled: boolean }>("/api/v1/tenant/feed/settings", { greetingsEnabled }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["feed"] });
      toast.success("Feed settings updated.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const posts = feed?.posts ?? [];
  const greetings = useMemo(() => feed?.greetings ?? [], [feed]);

  return (
    <>
      <PageHeader
        icon={MessagesSquare}
        title="Team feed"
        description="Share updates, celebrate birthdays and anniversaries, and see pinned announcements."
      />

      {feedQ.error ? (
        <InlineErrorMessage
          message={feedQ.error.message}
          error={feedQ.error}
          onRetry={() => void feedQ.refetch()}
        />
      ) : feedQ.isLoading ? (
        <>
          <Skeleton className="h-28 w-full rounded-lg" />
          <Skeleton className="h-36 w-full rounded-lg" />
        </>
      ) : (
        <div className="space-y-4">
          {feed?.greetingsEnabled && greetings.length > 0 && (
            <section aria-labelledby="celebrations-heading" className="space-y-2">
              <h2 id="celebrations-heading" className="text-sm font-semibold">
                Celebrations
              </h2>
              <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {greetings.map((greeting) => (
                  <Card key={`${greeting.type}-${greeting.employeeId}-${greeting.date}`} className="p-0 shadow-xs">
                    <CardContent className="flex items-start gap-3 p-4">
                      <span className="mt-0.5 text-primary-strong" aria-hidden="true">
                        {greeting.type === "BIRTHDAY" ? (
                          <Gift className="h-5 w-5" />
                        ) : (
                          <CalendarDays className="h-5 w-5" />
                        )}
                      </span>
                      <div className="min-w-0">
                        <p className="text-sm font-semibold">
                          {greeting.name}
                          {greeting.today && (
                            <Badge variant="outline" className="ml-2 text-2xs">
                              Today
                            </Badge>
                          )}
                        </p>
                        <p className="text-xs text-muted-foreground">
                          {greeting.type === "BIRTHDAY"
                            ? `Birthday · turns ${greeting.count}`
                            : `Work anniversary · ${greeting.count} ${greeting.count === 1 ? "year" : "years"}`}
                        </p>
                        <p className="mt-1 text-xs text-muted-foreground">{greeting.date}</p>
                      </div>
                    </CardContent>
                  </Card>
                ))}
              </div>
            </section>
          )}

          {canWrite && (
            <div className="flex items-center justify-between gap-3 rounded-lg border p-3">
              <div>
                <Label htmlFor="feed-greetings-enabled">Birthday and anniversary cards</Label>
                <p className="text-xs text-muted-foreground">
                  Automatically show upcoming celebrations from employee dates on the team feed.
                </p>
              </div>
              <Switch
                id="feed-greetings-enabled"
                checked={feed?.greetingsEnabled ?? true}
                disabled={settingsMutation.isPending}
                onCheckedChange={(checked) => settingsMutation.mutate(checked)}
              />
            </div>
          )}

          {(feed?.pinnedAnnouncements ?? []).length > 0 && (
            <section aria-labelledby="pinned-announcements-heading" className="space-y-2">
              <div className="flex items-center justify-between">
                <h2 id="pinned-announcements-heading" className="text-sm font-semibold">
                  Pinned announcements
                </h2>
                <a href="/app/announcements" className="text-xs font-medium text-primary-strong underline-offset-4 hover:underline">
                  See all announcements
                </a>
              </div>
              <div className="space-y-3">
                {(feed?.pinnedAnnouncements ?? []).map((announcement) => (
                  <Card key={announcement.id} className="border-primary/40 bg-primary/5 p-0 shadow-xs">
                    <CardContent className="space-y-1.5 p-4">
                      <div className="flex flex-wrap items-center gap-2">
                        <Badge variant="outline" className="border-primary/30 bg-primary/10 text-primary-strong">
                          <Pin className="mr-1 h-3 w-3" aria-hidden="true" /> Pinned
                        </Badge>
                        <p className="font-semibold">{announcement.title}</p>
                      </div>
                      <p className="whitespace-pre-line text-sm text-muted-foreground line-clamp-3">
                        {announcement.body}
                      </p>
                      <p className="text-xs text-muted-foreground">
                        {announcement.publishedBy} · {timeAgo(announcement.publishedAt)}
                      </p>
                    </CardContent>
                  </Card>
                ))}
              </div>
            </section>
          )}

          <Card className="p-0 shadow-xs">
            <CardContent className="space-y-2 p-4">
              <Label htmlFor="feed-post-body">Share something with your team</Label>
              <Textarea
                id="feed-post-body"
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                placeholder="Write a post…"
                rows={3}
                maxLength={2000}
              />
              <div className="flex items-center justify-between gap-2">
                <p className="text-xs text-muted-foreground">Visible to everyone in your workspace.</p>
                <Button
                  size="sm"
                  disabled={!draft.trim() || postMutation.isPending}
                  onClick={() => postMutation.mutate(draft.trim())}
                >
                  <Send className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" />
                  {postMutation.isPending ? "Posting…" : "Post"}
                </Button>
              </div>
            </CardContent>
          </Card>

          <section aria-labelledby="feed-posts-heading" className="space-y-3">
            <h2 id="feed-posts-heading" className="text-sm font-semibold">
              Team posts
            </h2>
            {posts.length === 0 ? (
              <EmptyState
                icon={MessageSquare}
                title="No posts yet"
                description="Start the conversation — share a team update or a quick thank-you."
              />
            ) : (
              posts.map((post) => {
                const reactionByEmoji = new Map<string, AnnouncementReactionDTO>(
                  post.reactions.map((r) => [r.emoji, r])
                );
                const canDelete = canWrite || post.authorEmail === session?.user.email;
                return (
                  <Card key={post.id} className="p-0 shadow-xs">
                    <CardContent className="space-y-2.5 p-4">
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="text-sm font-semibold">{post.authorName}</p>
                          <p className="text-xs text-muted-foreground">{timeAgo(post.createdAt)}</p>
                        </div>
                        {canDelete && (
                          <Button
                            variant="ghost"
                            size="icon"
                            className="h-8 w-8 shrink-0 text-muted-foreground hover:text-danger"
                            aria-label="Delete post"
                            disabled={deleteMutation.isPending}
                            onClick={() => setDeleteTarget(post)}
                          >
                            <Trash2 className="h-4 w-4" aria-hidden="true" />
                          </Button>
                        )}
                      </div>
                      <p className="whitespace-pre-line text-sm">{post.body}</p>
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
                              onClick={() => reactionMutation.mutate({ postId: post.id, emoji })}
                            >
                              <span aria-hidden="true">{emoji}</span>
                              {summary ? summary.count : ""}
                            </Button>
                          );
                        })}
                      </div>
                    </CardContent>
                  </Card>
                );
              })
            )}
          </section>
        </div>
      )}

      <ConfirmDialog
        open={deleteTarget !== null}
        onOpenChange={(open) => {
          if (!open) setDeleteTarget(null);
        }}
        title="Delete post?"
        description="This post and its reactions will be removed from the team feed for everyone."
        confirmLabel="Delete"
        destructive
        onConfirm={async () => {
          if (deleteTarget) await deleteMutation.mutateAsync(deleteTarget.id);
        }}
      />
    </>
  );
}
