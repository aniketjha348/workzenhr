"use client";

// WorkZen HR — Recruitment module: pipeline kanban, job openings,
// interview scheduling/feedback and hiring analytics.
// Tabs and dialogs live in sibling files (PipelineTab, OpeningsTab,
// InterviewsTab, AnalyticsTab, CandidateDialog, JobDialog); the
// page-level queries stay here.
import { startTransition, useCallback, useDeferredValue, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { CandidateDTO, InterviewDTO, JobOpeningDTO, RecruitmentAnalytics } from "@/modules/recruitment/types";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { useUrlString, useWriteUrlParams } from "@/shared/utils/use-url-state.client";
import { PipelineTab } from "./PipelineTab";
import { OpeningsTab } from "./OpeningsTab";
import { InterviewsTab, FeedbackDialog } from "./InterviewsTab";
import { AnalyticsTab } from "./AnalyticsTab";
import { CandidateDialog } from "./CandidateDialog";
import { JobDialog } from "./JobDialog";

type TabKey = "pipeline" | "openings" | "interviews" | "analytics";

export default function RecruitmentPage() {
  const session = useTenantSession();

  if (session?.tenant.features?.recruitment === false) {
    return (
      <>
        <PageHeader title="Recruitment" description="Track job openings, candidates and interviews." />
        <RestrictedState what="use recruitment — it is not enabled on your plan" />
      </>
    );
  }

  return <RecruitmentModule />;
}

function RecruitmentModule() {
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "recruitment:write");

  // URL Batch 3: ?tab= (pipeline stripped) and ?jobFilter= (ALL stripped).
  // Garbage tabs narrow to "pipeline" WITHOUT write-back. pipelineSearch
  // stays local on purpose (free text / PII — Wave-C decision).
  const [tabParam, setTabParam] = useUrlString("tab", "pipeline");
  const tab: TabKey =
    tabParam === "openings" || tabParam === "interviews" || tabParam === "analytics" ? tabParam : "pipeline";
  const [jobFilter, setJobFilter] = useUrlString("jobFilter", "ALL");
  const writeParams = useWriteUrlParams();
  // Lifted (Batch 3a): pipeline search survives tab switches now, like jobFilter.
  const [pipelineSearch, setPipelineSearch] = useState("");
  // URL Batch 4: ?candidate=<id> (empty stripped = dialog closed). Open/close
  // use replace (unlike tab/filter pushes) so Back cannot resurrect a
  // dismissed dialog. candidatesQ is also enabled when candidate is
  // non-empty (below), so a deep link resolves on non-pipeline tabs too;
  // unknown/filtered-out ids simply resolve to no dialog, silently.
  const [candidate, setCandidate] = useUrlString("candidate", "");
  const openCandidate = useCallback((id: string) => setCandidate(id, { replace: true }), [setCandidate]);
  const [jobDialog, setJobDialog] = useState<{ open: boolean; job: JobOpeningDTO | null }>({ open: false, job: null });
  const [feedbackInterview, setFeedbackInterview] = useState<InterviewDTO | null>(null);

  // Server-side candidate search: the list is capped at the backend page
  // maximum (100), so a name outside the first page could never be found by
  // the client-side filter alone. The deferred term goes to the API; the
  // client filter still applies for instant feedback on loaded rows.
  const deferredSearch = useDeferredValue(pipelineSearch.trim());

  const jobsQ = useQuery({
    queryKey: ["recruitment-jobs"],
    queryFn: () => api.get<ListResponse<JobOpeningDTO>>("/api/v1/tenant/recruitment/jobs?pageSize=100"),
  });
  const candidatesQ = useQuery({
    queryKey: ["recruitment-candidates", jobFilter, deferredSearch],
    queryFn: () => {
      const params = new URLSearchParams({ pageSize: "100" });
      if (jobFilter !== "ALL") params.set("jobId", jobFilter);
      if (deferredSearch) params.set("search", deferredSearch);
      return api.get<ListResponse<CandidateDTO>>(
        `/api/v1/tenant/recruitment/candidates?${params.toString()}`
      );
    },
    enabled: tab === "pipeline" || candidate !== "",
  });
  const interviewsQ = useQuery({
    queryKey: ["recruitment-interviews"],
    queryFn: () => api.get<ListResponse<InterviewDTO>>("/api/v1/tenant/recruitment/interviews?pageSize=100"),
    enabled: tab === "interviews",
  });
  const analyticsQ = useQuery({
    queryKey: ["recruitment-analytics"],
    queryFn: () => api.get<RecruitmentAnalytics>("/api/v1/tenant/recruitment/analytics"),
    enabled: tab === "analytics",
  });

  const selectedCandidate = candidatesQ.data?.rows.find((c) => c.id === candidate) ?? null;

  return (
    <>
      <PageHeader
        title="Recruitment"
        description="Track openings, move candidates through the pipeline and keep interviews on schedule."
      />
      <SegmentedTabs
        tabs={[
          { key: "pipeline", label: "Pipeline" },
          { key: "openings", label: "Openings" },
          { key: "interviews", label: "Interviews" },
          { key: "analytics", label: "Analytics" },
        ]}
        active={tab}
        onChange={(k) => startTransition(() => setTabParam(k))}
      />

      {tab === "pipeline" && (
        <PipelineTab
          loading={candidatesQ.isLoading}
          error={candidatesQ.error?.message}
          candidates={candidatesQ.data?.rows ?? []}
          total={candidatesQ.data?.total}
          jobs={jobsQ.data?.rows ?? []}
          jobFilter={jobFilter}
          onJobFilter={setJobFilter}
          search={pipelineSearch}
          onSearch={setPipelineSearch}
          canWrite={canWrite}
          onOpenCandidate={openCandidate}
          onRetry={() => void candidatesQ.refetch()}
        />
      )}

      {tab === "openings" && (
        <OpeningsTab
          loading={jobsQ.isLoading}
          error={jobsQ.error?.message}
          jobs={jobsQ.data?.rows ?? []}
          canWrite={canWrite}
          onEdit={(job) => setJobDialog({ open: true, job })}
          onCreate={() => setJobDialog({ open: true, job: null })}
          onViewCandidates={(jobId) => {
            // Atomic: jobFilter + back to pipeline tab in one history entry
            // (tab=undefined strips the default "pipeline").
            writeParams({ jobFilter: jobId, tab: undefined });
          }}
          onRetry={() => void jobsQ.refetch()}
        />
      )}

      {tab === "interviews" && (
        <InterviewsTab
          loading={interviewsQ.isLoading}
          error={interviewsQ.error?.message}
          interviews={interviewsQ.data?.rows ?? []}
          canWrite={canWrite}
          onFeedback={setFeedbackInterview}
          onRetry={() => void interviewsQ.refetch()}
        />
      )}

      {tab === "analytics" && (
        <AnalyticsTab
          loading={analyticsQ.isLoading}
          error={analyticsQ.error?.message}
          data={analyticsQ.data ?? null}
          onRetry={() => void analyticsQ.refetch()}
        />
      )}

      {selectedCandidate && (
        <CandidateDialog
          candidate={selectedCandidate}
          canWrite={canWrite}
          onClose={() => setCandidate("", { replace: true })}
        />
      )}

      <JobDialog
        key={jobDialog.open ? jobDialog.job?.id ?? "new" : "closed"}
        open={jobDialog.open}
        job={jobDialog.job}
        canWrite={canWrite}
        onOpenChange={(open) => setJobDialog((s) => ({ ...s, open }))}
      />

      {feedbackInterview && (
        <FeedbackDialog interview={feedbackInterview} canWrite={canWrite} onClose={() => setFeedbackInterview(null)} />
      )}
    </>
  );
}
