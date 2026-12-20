"use client";

// WorkZen HR — Announcements feed: inline composer (permission-gated)
// and an infinite feed with priority chips, department targeting, pinning,
// per-card acknowledgements and deletion.

import { useCallback } from "react";
import { useInfiniteQuery } from "@tanstack/react-query";
import { Megaphone } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import type { AnnouncementDTO } from "@/modules/communications/types";
import type { ListResponse } from "@/shared/types/common.types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Composer } from "./AnnouncementComposer";
import { AnnouncementCard } from "./AnnouncementCard";

const PAGE_SIZE = 8;

export default function AnnouncementsPage() {
  const permissions = usePermissions();
  const canRead = hasPerm(permissions, "announcements:read");

  if (!canRead) {
    return (
      <>
        <PageHeader icon={Megaphone} animate title="Announcements" description="Workspace-wide news and updates." />
        <RestrictedState what="read announcements" />
      </>
    );
  }

  return <AnnouncementsModule />;
}

function AnnouncementsModule() {
  const session = useTenantSession();
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "announcements:write");

  const feed = useInfiniteQuery({
    queryKey: ["announcements"],
    queryFn: ({ pageParam }) =>
      api.get<ListResponse<AnnouncementDTO>>(`/api/v1/tenant/announcements?page=${pageParam}&pageSize=${PAGE_SIZE}`),
    initialPageParam: 1,
    getNextPageParam: (last) => (last.page * last.pageSize < last.total ? last.page + 1 : undefined),
  });
  const refetchFeed = feed.refetch;
  const handleRetry = useCallback(() => {
    void refetchFeed();
  }, [refetchFeed]);

  const rows = feed.data?.pages.flatMap((p) => p.rows) ?? [];

  return (
    <>
      <PageHeader
        icon={Megaphone}
        title="Announcements"
        description={
          canWrite
            ? "Broadcast news to everyone or a single department."
            : "News and updates from your workspace admins."
        }
      />
      {canWrite && <Composer />}
      <section className="space-y-4">
        {feed.error && rows.length === 0 ? (
          <InlineErrorMessage message={feed.error.message} error={feed.error} onRetry={handleRetry} />
        ) : feed.isLoading && rows.length === 0 ? (
          <>
            <Skeleton className="h-28 w-full rounded-lg" />
            <Skeleton className="h-36 w-full rounded-lg" />
            <Skeleton className="h-28 w-full rounded-lg" />
          </>
        ) : rows.length === 0 ? (
          <EmptyState
            icon={Megaphone}
            title="No announcements yet"
            description={canWrite ? "Publish the first announcement to your workspace." : "Check back soon — nothing has been posted yet."}
          />
        ) : (
          <>
            {rows.map((a) => (
              <AnnouncementCard key={a.id} announcement={a} canManage={canWrite || a.publishedBy === session?.user.email} />
            ))}
            {feed.hasNextPage && (
              <div className="flex justify-center pt-2">
                <Button variant="outline" onClick={() => feed.fetchNextPage()} disabled={feed.isFetchingNextPage}>
                  {feed.isFetchingNextPage ? "Loading…" : "Load more"}
                </Button>
              </div>
            )}
            {feed.isFetchNextPageError && (
              <InlineErrorMessage message={feed.error?.message ?? "Failed to load more"} error={feed.error} onRetry={() => feed.fetchNextPage()} />
            )}
            <p className="text-center text-xs text-muted-foreground">
              Showing {rows.length} of {feed.data?.pages[feed.data.pages.length - 1]?.total ?? rows.length} announcements
            </p>
          </>
        )}
      </section>
    </>
  );
}
