"use client";

// Recruitment — Pipeline (kanban) tab, split from RecruitmentPage.tsx:
// stage columns of candidate cards with job/search filters and the
// add-candidate dialog mount.
import { memo, useCallback, useDeferredValue, useMemo, useState } from "react";
import { Search, UserPlus } from "lucide-react";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString } from "@/shared/utils/use-url-state.client";
import { statusLabel, timeAgo } from "@/shared/utils/format";
import type { CandidateDTO, JobOpeningDTO } from "@/modules/recruitment/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { StarRating } from "@/modules/performance/ui/StarRating";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { STAGES, SOURCE_OPTIONS } from "./recruitment-constants";
import { AddCandidateDialog } from "./AddCandidateDialog";
// ---------- Pipeline (kanban) ----------

export function PipelineTab({
  loading,
  error,
  candidates,
  total,
  hasMore,
  loadingMore,
  onLoadMore,
  jobs,
  jobFilter,
  onJobFilter,
  search,
  onSearch,
  canWrite,
  onOpenCandidate,
  onRetry,
}: {
  loading?: boolean;
  error?: string;
  candidates: CandidateDTO[];
  total?: number;
  hasMore?: boolean;
  loadingMore?: boolean;
  onLoadMore?: () => void;
  jobs: JobOpeningDTO[];
  jobFilter: string;
  onJobFilter: (v: string) => void;
  search: string;
  onSearch: (v: string) => void;
  canWrite: boolean;
  onOpenCandidate: (id: string) => void;
  onRetry?: () => void;
}) {
  const route = useRoute();
  const [addOpen, setAddOpen] = useState(false);
  const actionParam = route.query.action;
  const effectiveAddOpen = addOpen || (canWrite && actionParam === "new");
  const handleAddOpenChange = useCallback(
    (next: boolean) => {
      setAddOpen(next);
      if (!next && actionParam === "new") {
        navigate(`${route.path}${buildQueryString(route.query, { action: undefined })}`, { replace: true });
      }
    },
    [actionParam, route.path, route.query],
  );
  // Deferred (Pattern B, client filter — pure win, no network): typing stays
  // instant while the ≤100-card filter/bucket work settles behind it.
  const deferredSearch = useDeferredValue(search);
  const filtered = useMemo(() => {
    const q = deferredSearch.trim().toLowerCase();
    if (!q) return candidates;
    return candidates.filter((c) => c.name.toLowerCase().includes(q) || c.email.toLowerCase().includes(q));
  }, [candidates, deferredSearch]);

  const byStage = useMemo(
    () => STAGES.map((stage) => ({ stage, rows: filtered.filter((c) => c.stage === stage) })),
    [filtered]
  );
  const searchStale = search !== deferredSearch;

  return (
    <div className="space-y-4">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="flex flex-1 flex-wrap items-end gap-3">
          <FilterSelect
            label="Job opening"
            value={jobFilter}
            onChange={onJobFilter}
            placeholder="All openings"
            options={jobs.map((j) => ({ value: j.id, label: j.title }))}
            className="min-w-52"
          />
          <div className="relative min-w-48 flex-1 sm:max-w-64">
            <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              value={search}
              onChange={(e) => onSearch(e.target.value)}
              placeholder="Search name or email…"
              className="min-h-11 sm:h-9 sm:min-h-9 pl-8"
              aria-label="Search candidates"
            />
          </div>
        </div>
        <div className="flex items-center gap-3">
          <p className="text-xs text-muted-foreground">
            {filtered.length} of {total ?? filtered.length} candidates
            {candidates.length > 0 && ` · ${candidates.length} loaded`} · click a card to update
          </p>
          {canWrite && (
            <Button onClick={() => setAddOpen(true)}>
              <UserPlus className="mr-1.5 h-4 w-4" /> Add candidate
            </Button>
          )}
        </div>
      </div>

      {error ? (
        <InlineErrorMessage message={error} onRetry={onRetry} />
      ) : loading ? (
        <div className="flex gap-4 overflow-hidden">
          {STAGES.map((s) => (
            <div key={s} className="w-72 shrink-0 space-y-3">
              <Skeleton className="h-9 w-full" />
              <Skeleton className="h-24 w-full" />
              <Skeleton className="h-24 w-full" />
            </div>
          ))}
        </div>
      ) : candidates.length === 0 ? (
        <EmptyState
          icon={UserPlus}
          title="No candidates yet"
          description={jobFilter !== "ALL" ? "This opening has no candidates so far." : "Candidates appear here as soon as they are added to an opening."}
          action={canWrite ? (
            <Button onClick={() => setAddOpen(true)}>
              <UserPlus className="mr-1.5 h-4 w-4" /> Add candidate
            </Button>
          ) : undefined}
        />
      ) : filtered.length === 0 ? (
        <EmptyState
          icon={Search}
          title="No candidates match your search"
          description="Try a different name or email, or clear the search to see every candidate."
          action={
            <Button variant="outline" onClick={() => onSearch("")}>
              Clear search
            </Button>
          }
        />
      ) : (
        <div
          tabIndex={0}
          aria-label="Candidate pipeline by stage"
          className={`flex gap-4 overflow-x-auto pb-2 transition-opacity ${searchStale ? "opacity-60" : ""}`}
          aria-busy={searchStale || undefined}
        >
          {byStage.map((col) => (
            <KanbanColumn key={col.stage} stage={col.stage} rows={col.rows} onOpen={onOpenCandidate} />
          ))}
        </div>
      )}

      <AddCandidateDialog
        key={effectiveAddOpen ? "add-candidate" : "closed"}
        open={effectiveAddOpen}
        jobs={jobs}
        defaultJobId={jobFilter !== "ALL" ? jobFilter : ""}
        canWrite={canWrite}
        onOpenChange={handleAddOpenChange}
      />

      {hasMore && (
        <div className="flex justify-center">
          <Button variant="outline" onClick={onLoadMore} disabled={loadingMore}>
            {loadingMore
              ? "Loading more…"
              : `Load more candidates (${candidates.length} of ${total ?? "?"})`}
          </Button>
        </div>
      )}
    </div>
  );
}

function KanbanColumn({ stage, rows, onOpen }: { stage: string; rows: CandidateDTO[]; onOpen: (id: string) => void }) {
  return (
    <div className="w-72 shrink-0">
      <div className="flex items-center justify-between rounded-lg border bg-muted/40 px-3 py-2">
        <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          {statusLabel(stage)}
        </h3>
        <Badge variant="secondary" className="tabular-nums">{rows.length}</Badge>
      </div>
      <div className="mt-3 space-y-2">
        {rows.map((c) => (
          <CandidateCard key={c.id} candidate={c} onOpen={onOpen} />
        ))}
        {rows.length === 0 && (
          <p className="rounded-lg border border-dashed px-3 py-6 text-center text-xs text-muted-foreground">
            No candidates
          </p>
        )}
      </div>
    </div>
  );
}

// Memoized (Batch 3a): onOpen is the stable useCallback openCandidate from
// RecruitmentModule, so with RQ-stable candidate refs the memo actually hits
// per keystroke. (canWrite was declared but never used — dropped.)
const CandidateCard = memo(function CandidateCard({
  candidate: c,
  onOpen,
}: {
  candidate: CandidateDTO;
  onOpen: (id: string) => void;
}) {
  const sourceLabel = SOURCE_OPTIONS.find((s) => s.value === c.source)?.label ?? statusLabel(c.source);
  return (
    <Card
      className="cursor-pointer shadow-xs transition-shadow hover:shadow-md focus-visible:border-ring focus-visible:shadow-md"
      onClick={() => onOpen(c.id)}
      role="button"
      tabIndex={0}
      aria-label={`Open candidate ${c.name}`}
      onKeyDown={(e) => {
        if (e.key === "Enter" || e.key === " ") {
          e.preventDefault();
          onOpen(c.id);
        }
      }}
    >
      <CardContent className="space-y-2 p-3">
        <div className="flex items-start justify-between gap-2">
          <div className="min-w-0">
            <p className="truncate text-sm font-medium">{c.name}</p>
            <p className="truncate text-xs text-muted-foreground">{c.email}</p>
          </div>
          <UserAvatar name={c.name} className="h-7 w-7" />
        </div>
        <StarRating value={c.rating} />
        <p className="truncate text-xs text-muted-foreground">{c.jobTitle}</p>
        <div className="flex items-center justify-between gap-2 pt-0.5">
          {c.source ? <Badge variant="outline" className="text-xs">{sourceLabel}</Badge> : <span />}
          <p className="text-xs text-muted-foreground">{timeAgo(c.appliedAt)}</p>
        </div>
      </CardContent>
    </Card>
  );
});
