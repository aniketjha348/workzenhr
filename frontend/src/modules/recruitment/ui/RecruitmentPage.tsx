"use client";

// WorkZen HR — Recruitment module: pipeline kanban, job openings,
// interview scheduling/feedback and hiring analytics.
// Tabs and dialogs live in sibling files (PipelineTab, OpeningsTab,
// InterviewsTab, AnalyticsTab, CandidateDialog, JobDialog); the
// page-level queries stay here.
import { startTransition, useCallback, useDeferredValue, useId, useState } from "react";
import { Briefcase } from "lucide-react";
import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { CandidateDTO, InterviewDTO, JobOpeningDTO, RecruitmentAnalytics } from "@/modules/recruitment/types";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { useUrlString, useWriteUrlParams } from "@/shared/utils/use-url-state.client";
import { useOffers } from "./offer-trail";
import { PipelineTab, type PipelineView } from "./PipelineTab";
import { OpeningsTab } from "./OpeningsTab";
import { InterviewsTab, FeedbackDialog } from "./InterviewsTab";
import { AnalyticsTab } from "./AnalyticsTab";
import { RequisitionsTab } from "./RequisitionsTab";
import { CandidateDialog } from "./CandidateDialog";
import { JobDialog } from "./JobDialog";
import {
  RECRUITMENT_PAGE_SIZE,
  flattenRecruitmentPages,
  nextRecruitmentPage,
  recruitmentTotal,
} from "./recruitment-pagination";

type TabKey = "pipeline" | "openings" | "requisitions" | "interviews" | "analytics";

export default function RecruitmentPage() {
  const tabsId = useId();
  const session = useTenantSession();
  const planModules = session?.planModules ?? [];

  if (session?.tenant.features?.recruitment === false || !planModules.includes("recruitment")) {
    return (
      <>
        <PageHeader icon={Briefcase} animate title="Recruitment" description="Track job openings, candidates and interviews." />
        <RestrictedState what="use recruitment — it is not enabled on your plan" />
      </>
    );
  }

  return <RecruitmentModule />;
}

function RecruitmentModule() {
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "recruitment:write");
  const canManageOffers = hasPerm(permissions, "lifecycle:manage");

  // URL Batch 3: ?tab= (pipeline stripped) and ?jobFilter= (ALL stripped).
  // Garbage tabs narrow to "pipeline" WITHOUT write-back. pipelineSearch
  // stays local on purpose (free text / PII — Wave-C decision).
  const [tabParam, setTabParam] = useUrlString("tab", "pipeline");
  const tab: TabKey =
    tabParam === "openings" || tabParam === "requisitions" || tabParam === "interviews" || tabParam === "analytics"
      ? tabParam
      : "pipeline";
  const [jobFilter, setJobFilter] = useUrlString("jobFilter", "ALL");
  // Board is the default; the list fallback is a URL-backed view choice.
  const [viewParam, setViewParam] = useUrlString("view", "board");
  const view: PipelineView = viewParam === "list" ? "list" : "board";
  const writeParams = useWriteUrlParams();
  // Lifted (Batch 3a): pipeline search survives tab switches now, like jobFilter.
  const [pipelineSearch, setPipelineSearch] = useState("");
  // URL Batch 4: ?candidate=<id> (empty stripped = dialog closed). Open/close
  // use replace (unlike tab/filter pushes) so Back cannot resurrect a
  // dismissed dialog. candidatesQ is also enabled when candidate is
  // non-empty (below), so a deep link resolves on non-pipeline tabs too;
  // unknown/filtered-out ids simply resolve to no dialog, silently.
  const [candidate, setCandidate] = useUrlString("candidate", "");
  // Stage intent from a board drop (e.g. HIRED opens the hire handoff); it is
  // local, not URL state, because it is a one-shot dialog hint.
  const [candidateStageIntent, setCandidateStageIntent] = useState<string | null>(null);
  const openCandidate = useCallback(
    (id: string, stageIntent?: string) => {
      setCandidateStageIntent(stageIntent ?? null);
      setCandidate(id, { replace: true });
    },
    [setCandidate]
  );
  const closeCandidate = useCallback(() => {
    setCandidateStageIntent(null);
    setCandidate("", { replace: true });
  }, [setCandidate]);
  const [jobDialog, setJobDialog] = useState<{ open: boolean; job: JobOpeningDTO | null }>({ open: false, job: null });
  const [feedbackInterview, setFeedbackInterview] = useState<InterviewDTO | null>(null);

  // Server-side candidate search: the boards accumulate pages, so a name
  // outside the first page is found by the server search instead of being
  // silently dropped by a fixed first-page cap. The deferred term goes to the
  // API; the client filter still applies for instant feedback on loaded rows.
  const deferredSearch = useDeferredValue(pipelineSearch.trim());

  const jobsQ = useInfiniteQuery({
    queryKey: ["recruitment-jobs"],
    queryFn: ({ pageParam }) => api.get<ListResponse<JobOpeningDTO>>(
      `/api/v1/tenant/recruitment/jobs?page=${pageParam}&pageSize=${RECRUITMENT_PAGE_SIZE}`),
    initialPageParam: 1,
    getNextPageParam: nextRecruitmentPage,
  });
  const candidatesQ = useInfiniteQuery({
    queryKey: ["recruitment-candidates", jobFilter, deferredSearch],
    queryFn: ({ pageParam }) => {
      const params = new URLSearchParams({
        page: String(pageParam),
        pageSize: String(RECRUITMENT_PAGE_SIZE),
      });
      if (jobFilter !== "ALL") params.set("jobId", jobFilter);
      if (deferredSearch) params.set("search", deferredSearch);
      return api.get<ListResponse<CandidateDTO>>(
        `/api/v1/tenant/recruitment/candidates?${params.toString()}`
      );
    },
    initialPageParam: 1,
    getNextPageParam: nextRecruitmentPage,
    enabled: tab === "pipeline" || candidate !== "",
  });
  const interviewsQ = useInfiniteQuery({
    queryKey: ["recruitment-interviews"],
    queryFn: ({ pageParam }) => api.get<ListResponse<InterviewDTO>>(
      `/api/v1/tenant/recruitment/interviews?page=${pageParam}&pageSize=${RECRUITMENT_PAGE_SIZE}`),
    initialPageParam: 1,
    getNextPageParam: nextRecruitmentPage,
    enabled: tab === "interviews",
  });
  const analyticsQ = useQuery({
    queryKey: ["recruitment-analytics"],
    queryFn: () => api.get<RecruitmentAnalytics>("/api/v1/tenant/recruitment/analytics"),
    enabled: tab === "analytics",
  });
  // Offer trail (lifecycle-owned; gated lifecycle:manage). Only requested
  // when the role can read it, so the board never renders a permission error.
  const offersQ = useOffers(canManageOffers);

  const jobs = flattenRecruitmentPages(jobsQ.data?.pages);
  const candidates = flattenRecruitmentPages(candidatesQ.data?.pages);
  const interviews = flattenRecruitmentPages(interviewsQ.data?.pages);
  const selectedCandidate = candidates.find((c) => c.id === candidate) ?? null;
  const selectedJob = selectedCandidate
    ? jobs.find((j) => j.id === selectedCandidate.jobOpeningId) ?? null
    : null;

  return (
    <>
      <PageHeader
        icon={Briefcase}
        title="Recruitment"
        description="Track openings, move candidates through the pipeline and keep interviews on schedule."
      />
      <SegmentedTabs
        tabs={[
          { key: "pipeline", label: "Pipeline" },
          { key: "openings", label: "Openings" },
          { key: "requisitions", label: "Requisitions" },
          { key: "interviews", label: "Interviews" },
          { key: "analytics", label: "Analytics" },
        ]}
        active={tab}
        onChange={(k) => startTransition(() => setTabParam(k))}
        idPrefix={tabsId}
        panelMode="active"
        aria-label="Recruitment sections"
      />

      <SegmentedTabPanel idPrefix={tabsId} tabKey={tab} activeKey={tab} className="mt-4">
      {tab === "pipeline" && (
        <PipelineTab
          loading={candidatesQ.isLoading}
          error={candidatesQ.error?.message}
          candidates={candidates}
          total={recruitmentTotal(candidatesQ.data?.pages)}
          hasMore={candidatesQ.hasNextPage}
          loadingMore={candidatesQ.isFetchingNextPage}
          onLoadMore={() => void candidatesQ.fetchNextPage()}
          jobs={jobs}
          jobFilter={jobFilter}
          onJobFilter={setJobFilter}
          search={pipelineSearch}
          onSearch={setPipelineSearch}
          canWrite={canWrite}
          onOpenCandidate={openCandidate}
          onHireIntent={(id) => openCandidate(id, "HIRED")}
          offers={offersQ.data?.rows}
          view={view}
          onViewChange={setViewParam}
          onRetry={() => void candidatesQ.refetch()}
        />
      )}

      {tab === "openings" && (
        <OpeningsTab
          loading={jobsQ.isLoading}
          error={jobsQ.error?.message}
          jobs={jobs}
          total={recruitmentTotal(jobsQ.data?.pages)}
          hasMore={jobsQ.hasNextPage}
          loadingMore={jobsQ.isFetchingNextPage}
          onLoadMore={() => void jobsQ.fetchNextPage()}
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

      {tab === "requisitions" && <RequisitionsTab canWrite={canWrite} />}

      {tab === "interviews" && (
        <InterviewsTab
          loading={interviewsQ.isLoading}
          error={interviewsQ.error?.message}
          interviews={interviews}
          total={recruitmentTotal(interviewsQ.data?.pages)}
          hasMore={interviewsQ.hasNextPage}
          loadingMore={interviewsQ.isFetchingNextPage}
          onLoadMore={() => void interviewsQ.fetchNextPage()}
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
      </SegmentedTabPanel>

      {selectedCandidate && (
        <CandidateDialog
          candidate={selectedCandidate}
          job={selectedJob}
          offers={offersQ.data?.rows}
          initialStage={candidateStageIntent}
          canWrite={canWrite}
          onClose={closeCandidate}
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
