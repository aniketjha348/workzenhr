"use client";

// WorkZen HR - Surveys & eNPS (#117): the structured engagement surface next
// to lightweight polls. Members respond once per survey; surveys:manage
// holders create surveys and see anonymity-thresholded results.

import { useCallback, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { BarChart3, ClipboardList, Plus, Vote } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { SurveyDTO } from "@/modules/communications/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { MetricCard } from "@/components/shared/MetricCard";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { SurveyCard } from "./SurveyCard";
import { SurveyComposer } from "./SurveyComposer";

export default function SurveysPage() {
  const permissions = usePermissions();
  const canRespond = hasPerm(permissions, "surveys:respond");
  const canManage = hasPerm(permissions, "surveys:manage");
  if (!canRespond && !canManage) {
    return (
      <>
        <PageHeader icon={ClipboardList} animate title="Surveys" description="Structured engagement surveys and eNPS." />
        <RestrictedState what="view surveys" />
      </>
    );
  }
  return <SurveysModule canManage={canManage} />;
}

function SurveysModule({ canManage }: { canManage: boolean }) {
  const [composerOpen, setComposerOpen] = useState(false);

  const surveysQ = useQuery({
    queryKey: ["surveys"],
    queryFn: ({ signal }) => api.get<{ surveys: SurveyDTO[] }>("/api/v1/tenant/surveys", signal),
  });
  const refetch = surveysQ.refetch;
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const surveys = useMemo(() => surveysQ.data?.surveys ?? [], [surveysQ.data]);
  const stats = useMemo(() => {
    const open = surveys.filter((survey) => survey.status === "OPEN");
    return {
      open: open.length,
      unanswered: open.filter((survey) => !survey.respondedByMe).length,
      responses: surveys.reduce((sum, survey) => sum + survey.responseCount, 0),
    };
  }, [surveys]);

  return (
    <>
      <PageHeader
        icon={ClipboardList}
        title="Surveys"
        description={
          canManage
            ? "Run eNPS and pulse surveys with anonymity thresholds and aggregate results."
            : "Share feedback through your team's engagement surveys."
        }
        actions={
          canManage ? (
            <Button onClick={() => setComposerOpen(true)}>
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New survey
            </Button>
          ) : undefined
        }
      />

      {surveysQ.isLoading ? (
        <KpiSkeleton count={3} />
      ) : surveysQ.error ? null : (
        <div className="grid gap-4 sm:grid-cols-3">
          <MetricCard label="Open surveys" value={stats.open} icon={ClipboardList} iconColor="text-primary-strong" iconBgColor="bg-primary/10" description="Accepting responses" />
          <MetricCard label="My unanswered" value={stats.unanswered} icon={Vote} iconColor="text-warning-foreground dark:text-warning" iconBgColor="bg-warning-subtle" description={stats.unanswered > 0 ? "Waiting for your response" : "You are all caught up"} />
          <MetricCard label="Total responses" value={stats.responses} icon={BarChart3} iconColor="text-info" iconBgColor="bg-info-subtle" description="Across all surveys" />
        </div>
      )}

      <section className="space-y-4">
        {surveysQ.error ? (
          <InlineErrorMessage message={surveysQ.error.message} error={surveysQ.error} onRetry={handleRetry} />
        ) : surveysQ.isLoading ? (
          <>
            <Skeleton className="h-36 w-full rounded-lg" />
            <Skeleton className="h-36 w-full rounded-lg" />
          </>
        ) : surveys.length === 0 ? (
          <EmptyState
            icon={ClipboardList}
            headingLevel={2}
            title="No surveys yet"
            description={
              canManage
                ? "Create an eNPS or pulse survey to start collecting feedback."
                : "When your HR team opens a survey, it will appear here."
            }
            action={
              canManage ? (
                <Button size="sm" onClick={() => setComposerOpen(true)}>
                  <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New survey
                </Button>
              ) : undefined
            }
          />
        ) : (
          surveys.map((survey) => (
            <SurveyCard key={survey.id} survey={survey} canManage={canManage} />
          ))
        )}
      </section>

      {canManage && <SurveyComposer open={composerOpen} onOpenChange={setComposerOpen} />}
    </>
  );
}
