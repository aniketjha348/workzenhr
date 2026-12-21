"use client";

// WorkZen HR — Polls page: lightweight engagement polls (eNPS-style pulse
// checks). Everyone with polls:vote sees the feed and votes once per poll
// (changeable while open) with live result bars; managers (polls:manage)
// create polls, and close/reopen/delete them from the card controls.
import { useCallback, useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { BarChart3, ListChecks, Plus, Vote } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { PollDTO } from "@/modules/communications/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { MetricCard } from "@/components/shared/MetricCard";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { NewPollDialog } from "./NewPollDialog";
import { PollCard } from "./PollCard";

export default function PollsPage() {
  const permissions = usePermissions();
  if (!hasPerm(permissions, "polls:vote")) {
    return (
      <>
        <PageHeader icon={ListChecks} animate title="Polls" description="Quick pulse checks from your HR team." />
        <RestrictedState what="view polls" />
      </>
    );
  }
  return <PollsModule />;
}

function PollsModule() {
  const permissions = usePermissions();
  const canManage = hasPerm(permissions, "polls:manage");
  const [dialogOpen, setDialogOpen] = useState(false);
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 30_000);
    return () => clearInterval(timer);
  }, []);

  const pollsQ = useQuery({
    queryKey: ["polls"],
    queryFn: ({ signal }) => api.get<{ polls: PollDTO[] }>("/api/v1/tenant/polls", signal),
    // Light background refresh keeps the result bars "live" while the feed is open.
    refetchInterval: () =>
      typeof document !== "undefined" && document.visibilityState === "visible" ? 60_000 : false,
    refetchIntervalInBackground: false,
  });
  const refetchPolls = pollsQ.refetch;
  const handleRetry = useCallback(() => {
    void refetchPolls();
  }, [refetchPolls]);

  const polls = useMemo(() => pollsQ.data?.polls ?? [], [pollsQ.data]);
  const stats = useMemo(() => {
    const open = polls.filter((p) => p.status === "OPEN");
    const answerable = open.filter((p) => !p.closesAt || new Date(p.closesAt).getTime() > now);
    return {
      open: open.length,
      totalVotes: polls.reduce((sum, p) => sum + p.totalVotes, 0),
      unanswered: answerable.filter((p) => !p.myVoteOptionId).length,
    };
  }, [polls, now]);

  return (
    <>
      <PageHeader
        icon={ListChecks}
        title="Polls"
        description={
          canManage
            ? "Take the pulse of your workspace with quick single-question polls."
            : "Quick single-question polls from your HR team and leads."
        }
        actions={
          canManage ? (
            <Button onClick={() => setDialogOpen(true)}>
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New poll
            </Button>
          ) : undefined
        }
      />

      {pollsQ.isLoading ? (
        <KpiSkeleton count={3} />
      ) : pollsQ.error ? null : (
        <div className="grid gap-4 sm:grid-cols-3">
          <MetricCard label="Open polls" value={stats.open} icon={ListChecks} iconColor="text-primary-strong" iconBgColor="bg-primary/10" description="Accepting votes" />
          <MetricCard label="Total votes" value={stats.totalVotes} icon={BarChart3} iconColor="text-info" iconBgColor="bg-info-subtle" description="Across all polls" />
          <MetricCard
            label="My unanswered"
            value={stats.unanswered}
            icon={Vote}
            iconColor="text-warning-foreground dark:text-warning"
            iconBgColor="bg-warning-subtle"
            description={stats.unanswered > 0 ? "Waiting for your vote" : "You are all caught up"}
          />
        </div>
      )}

      <section className="space-y-4">
        {pollsQ.error ? (
          <InlineErrorMessage message={pollsQ.error.message} error={pollsQ.error} onRetry={handleRetry} />
        ) : pollsQ.isLoading ? (
          <>
            <Skeleton className="h-44 w-full rounded-lg" />
            <Skeleton className="h-44 w-full rounded-lg" />
            <Skeleton className="h-44 w-full rounded-lg" />
          </>
        ) : polls.length === 0 ? (
          <EmptyState
            icon={Vote}
            title="No polls yet"
            description={
              canManage
                ? "Create the first poll to take the pulse of your workspace."
                : "When your HR team posts a poll, it will show up here."
            }
            action={
              canManage ? (
                <Button size="sm" onClick={() => setDialogOpen(true)}>
                  <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New poll
                </Button>
              ) : undefined
            }
          />
        ) : (
          polls.map((p) => <PollCard key={p.id} poll={p} canManage={canManage} />)
        )}
      </section>

      {canManage && <NewPollDialog open={dialogOpen} onOpenChange={setDialogOpen} />}
    </>
  );
}
