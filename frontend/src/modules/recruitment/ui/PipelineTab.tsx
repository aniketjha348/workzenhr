"use client";

// Recruitment — Pipeline tab: the kanban board (drag-and-drop stage moves with
// optimistic updates), a keyboard-accessible "Move to" menu on every card and
// a plain list fallback for narrow screens / when dragging is not practical.
// Stage moves are audited server-side (tenant audit log) and still validated
// by the backend state machine; the board only offers legal transitions.
// Offer chips read the lifecycle offer trail linked by candidateRef.

import {
  memo, useCallback, useDeferredValue, useMemo, useState,
  type CSSProperties, type ReactNode,
} from "react";
import {
  DndContext,
  DragOverlay,
  MouseSensor,
  TouchSensor,
  closestCorners,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent,
  type DragStartEvent,
} from "@dnd-kit/core";
import { CSS } from "@dnd-kit/utilities";
import { useMutation, useQueryClient, type InfiniteData } from "@tanstack/react-query";
import { toast } from "sonner";
import {
  GripVertical,
  LayoutGrid,
  List,
  MoreHorizontal,
  Search,
  UserPlus,
  Users,
} from "lucide-react";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString } from "@/shared/utils/use-url-state.client";
import { statusLabel, statusStyle, timeAgo } from "@/shared/utils/format";
import type { ListResponse } from "@/shared/types/common.types";
import type { CandidateDTO, JobOpeningDTO } from "@/modules/recruitment/types";
import type { OfferDto } from "@/modules/lifecycle/ui/lifecycle-v14-types";
import {
  isLegalCandidateTransition,
  nextCandidateStages,
} from "@/modules/recruitment/services/recruitment-logic";
import { api } from "@/shared/middleware/client-api.client";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { StarRating } from "@/modules/performance/ui/StarRating";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { STAGES, SOURCE_OPTIONS } from "./recruitment-constants";
import { effectiveOfferStatus, latestOfferByCandidate } from "./offer-trail";
import { AddCandidateDialog } from "./AddCandidateDialog";

export type PipelineView = "board" | "list";

// ---------- Pipeline ----------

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
  onHireIntent,
  offers,
  view = "board",
  onViewChange,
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
  /** Drag/menu drop on HIRED opens the hire handoff instead of a bare stage patch. */
  onHireIntent?: (id: string) => void;
  offers?: OfferDto[];
  view?: PipelineView;
  onViewChange?: (view: PipelineView) => void;
  onRetry?: () => void;
}) {
  const route = useRoute();
  const qc = useQueryClient();
  const hireIntent = onHireIntent ?? onOpenCandidate;
  const [addOpen, setAddOpen] = useState(false);
  const [activeId, setActiveId] = useState<string | null>(null);
  const [poolOnly, setPoolOnly] = useState(false);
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

  // Deferred (Pattern B, client filter): typing stays instant while the
  // filter/bucket work settles behind it.
  const deferredSearch = useDeferredValue(search);
  const filtered = useMemo(() => {
    const query = deferredSearch.trim().toLowerCase();
    const bySearch = !query
      ? candidates
      : candidates.filter((c) => c.name.toLowerCase().includes(query) || c.email.toLowerCase().includes(query));
    // Pool filter is client-side over loaded pages (an affordance, not a
    // server query): the hint under the toggle says so.
    return poolOnly ? bySearch.filter((c) => c.talentPool) : bySearch;
  }, [candidates, deferredSearch, poolOnly]);

  const offerByCandidate = useMemo(() => latestOfferByCandidate(offers), [offers]);
  const byStage = useMemo(
    () => STAGES.map((stage) => ({ stage, rows: filtered.filter((c) => c.stage === stage) })),
    [filtered]
  );
  const searchStale = search !== deferredSearch;
  const activeCandidate = activeId ? candidates.find((c) => c.id === activeId) ?? null : null;

  const move = useMutation({
    mutationFn: ({ id, stage }: { id: string; stage: string }) =>
      api.patch<{ candidate: CandidateDTO }>(`/api/v1/tenant/recruitment/candidates/${id}`, { stage }),
    onMutate: async ({ id, stage }) => {
      await qc.cancelQueries({ queryKey: ["recruitment-candidates"] });
      const previous = qc.getQueriesData<InfiniteData<ListResponse<CandidateDTO>>>({
        queryKey: ["recruitment-candidates"],
      });
      qc.setQueriesData<InfiniteData<ListResponse<CandidateDTO>>>(
        { queryKey: ["recruitment-candidates"] },
        (data) =>
          data
            ? {
                ...data,
                pages: data.pages.map((page) => ({
                  ...page,
                  rows: page.rows.map((c) => (c.id === id ? { ...c, stage } : c)),
                })),
              }
            : data
      );
      return { previous };
    },
    onError: (err: Error, _vars, context) => {
      for (const [key, data] of context?.previous ?? []) {
        qc.setQueryData(key, data);
      }
      toast.error(err.message);
    },
    onSuccess: (result, vars) => {
      toast.success(`${result.candidate.name} moved to ${statusLabel(vars.stage)}.`);
    },
    onSettled: async () => {
      await qc.invalidateQueries({ queryKey: ["recruitment-candidates"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-jobs"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-analytics"] });
    },
  });

  const requestMove = useCallback(
    (candidate: CandidateDTO, targetStage: string) => {
      if (candidate.stage === targetStage) return;
      if (!isLegalCandidateTransition(candidate.stage, targetStage)) {
        toast.error(`Cannot move from ${statusLabel(candidate.stage)} to ${statusLabel(targetStage)}.`);
        return;
      }
      if (targetStage === "HIRED") {
        // Hiring is a handoff (preboarding or direct employee), not a bare
        // stage patch: complete it in the dialog so the record is not skipped.
        hireIntent(candidate.id);
        return;
      }
      move.mutate({ id: candidate.id, stage: targetStage });
    },
    [move, hireIntent]
  );

  const sensors = useSensors(
    useSensor(MouseSensor, { activationConstraint: { distance: 6 } }),
    useSensor(TouchSensor, { activationConstraint: { delay: 250, tolerance: 5 } }),
  );

  const handleDragStart = (event: DragStartEvent) => setActiveId(String(event.active.id));
  const handleDragEnd = (event: DragEndEvent) => {
    setActiveId(null);
    const candidate = candidates.find((c) => c.id === String(event.active.id));
    const target = event.over ? String(event.over.id) : "";
    if (!candidate || !target) return;
    requestMove(candidate, target);
  };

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
              className="min-h-11 pl-8 sm:h-9 sm:min-h-9"
              aria-label="Search candidates"
            />
          </div>
          <Button
            variant={poolOnly ? "secondary" : "outline"}
            size="sm"
            className="min-h-11 sm:min-h-9"
            aria-pressed={poolOnly}
            onClick={() => setPoolOnly((value) => !value)}
            title="Filters the candidates loaded so far"
          >
            <Users className="mr-1.5 h-4 w-4" /> Talent pool
          </Button>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <p className="text-xs text-muted-foreground">
            {filtered.length} of {total ?? filtered.length} candidates
            {candidates.length > 0 && ` · ${candidates.length} loaded`}
          </p>
          <div className="flex rounded-md border p-0.5" role="group" aria-label="Pipeline view">
            <Button
              variant={view === "board" ? "secondary" : "ghost"}
              size="sm"
              className="h-7 px-2"
              aria-pressed={view === "board"}
              onClick={() => onViewChange?.("board")}
            >
              <LayoutGrid className="mr-1 h-3.5 w-3.5" /> Board
            </Button>
            <Button
              variant={view === "list" ? "secondary" : "ghost"}
              size="sm"
              className="h-7 px-2"
              aria-pressed={view === "list"}
              onClick={() => onViewChange?.("list")}
            >
              <List className="mr-1 h-3.5 w-3.5" /> List
            </Button>
          </div>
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
        poolOnly ? (
          <EmptyState
            icon={Users}
            title="No talent-pool candidates loaded"
            description="The pool filter applies to the candidates loaded so far. Clear it, or load more candidates first."
            action={
              <Button variant="outline" onClick={() => setPoolOnly(false)}>
                Clear pool filter
              </Button>
            }
          />
        ) : (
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
        )
      ) : view === "list" ? (
        <CandidateList
          rows={filtered}
          offerByCandidate={offerByCandidate}
          canWrite={canWrite}
          moving={move.isPending}
          onOpen={onOpenCandidate}
          onMove={requestMove}
        />
      ) : (
        <DndContext
          sensors={sensors}
          collisionDetection={closestCorners}
          onDragStart={handleDragStart}
          onDragEnd={handleDragEnd}
          onDragCancel={() => setActiveId(null)}
        >
          <div
            tabIndex={0}
            aria-label="Candidate pipeline by stage"
            className={`flex gap-4 overflow-x-auto pb-2 transition-opacity ${searchStale ? "opacity-60" : ""}`}
            aria-busy={searchStale || undefined}
          >
            {byStage.map((column) => (
              <KanbanColumn
                key={column.stage}
                stage={column.stage}
                rows={column.rows}
                canWrite={canWrite}
                activeStage={activeCandidate?.stage ?? null}
                offerByCandidate={offerByCandidate}
                onOpen={onOpenCandidate}
                onMove={requestMove}
              />
            ))}
          </div>
          <DragOverlay>
            {activeCandidate ? (
              <CandidateCardShell
                candidate={activeCandidate}
                offer={offerByCandidate.get(activeCandidate.id)}
                canWrite={false}
                overlay
                onOpen={() => {}}
                onMove={() => {}}
              />
            ) : null}
          </DragOverlay>
        </DndContext>
      )}

      <p className="text-xs text-muted-foreground">
        Candidate records are personal data: visible to recruitment readers only. Automatic archival after a
        retention window is not implemented yet, so records stay until your team removes them — handle deletion
        requests through your HR data-protection process.
      </p>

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

// ---------- Board ----------

function KanbanColumn({
  stage,
  rows,
  canWrite,
  activeStage,
  offerByCandidate,
  onOpen,
  onMove,
}: {
  stage: string;
  rows: CandidateDTO[];
  canWrite: boolean;
  activeStage: string | null;
  offerByCandidate: Map<string, OfferDto>;
  onOpen: (id: string) => void;
  onMove: (candidate: CandidateDTO, stage: string) => void;
}) {
  const { setNodeRef, isOver } = useDroppable({ id: stage, disabled: !canWrite });
  const legalTarget = activeStage !== null && isLegalCandidateTransition(activeStage, stage);
  const highlight = isOver && activeStage !== null
    ? legalTarget
      ? "border-primary bg-primary/5"
      : "border-destructive bg-destructive/5"
    : "";

  return (
    <div className="w-72 shrink-0">
      <div className="flex items-center justify-between rounded-lg border bg-muted/40 px-3 py-2">
        <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          {statusLabel(stage)}
        </h3>
        <Badge variant="secondary" className="tabular-nums">{rows.length}</Badge>
      </div>
      <div ref={setNodeRef} className={`mt-3 min-h-24 space-y-2 rounded-lg border border-transparent p-1 transition-colors ${highlight}`}>
        {rows.map((c) => (
          <CandidateCard
            key={c.id}
            candidate={c}
            offer={offerByCandidate.get(c.id)}
            canWrite={canWrite}
            onOpen={onOpen}
            onMove={onMove}
          />
        ))}
        {rows.length === 0 && (
          <p className="rounded-lg border border-dashed px-3 py-6 text-center text-xs text-muted-foreground">
            {activeStage && legalTarget ? `Drop to move to ${statusLabel(stage)}` : "No candidates"}
          </p>
        )}
      </div>
    </div>
  );
}

// Memoized: onOpen/onMove are stable useCallbacks from PipelineTab, so with
// RQ-stable candidate refs the memo hits per keystroke.
const CandidateCard = memo(function CandidateCard({
  candidate,
  offer,
  canWrite,
  onOpen,
  onMove,
}: {
  candidate: CandidateDTO;
  offer?: OfferDto;
  canWrite: boolean;
  onOpen: (id: string) => void;
  onMove: (candidate: CandidateDTO, stage: string) => void;
}) {
  const { attributes, listeners, setNodeRef, transform, isDragging } = useDraggable({
    id: candidate.id,
    data: { stage: candidate.stage },
    disabled: !canWrite,
  });

  return (
    <CandidateCardShell
      candidate={candidate}
      offer={offer}
      canWrite={canWrite}
      onOpen={onOpen}
      onMove={onMove}
      rootRef={setNodeRef}
      rootStyle={transform ? { transform: CSS.Translate.toString(transform) } : undefined}
      dragging={isDragging}
      dragHandle={
        canWrite ? (
          <button
            type="button"
            className="cursor-grab touch-none rounded p-1 text-muted-foreground hover:bg-muted active:cursor-grabbing"
            {...listeners}
            {...attributes}
            tabIndex={-1}
            aria-hidden="true"
          >
            <GripVertical className="h-4 w-4" />
          </button>
        ) : null
      }
    />
  );
});

/** Presentational card shared by the board and the drag overlay. */
function CandidateCardShell({
  candidate,
  offer,
  canWrite,
  onOpen,
  onMove,
  rootRef,
  rootStyle,
  dragging,
  overlay,
  dragHandle,
}: {
  candidate: CandidateDTO;
  offer?: OfferDto;
  canWrite: boolean;
  onOpen: (id: string) => void;
  onMove: (candidate: CandidateDTO, stage: string) => void;
  rootRef?: (node: HTMLElement | null) => void;
  rootStyle?: CSSProperties;
  dragging?: boolean;
  overlay?: boolean;
  dragHandle?: ReactNode;
}) {
  const sourceLabel = SOURCE_OPTIONS.find((s) => s.value === candidate.source)?.label ?? statusLabel(candidate.source);
  const offerStatus = offer ? effectiveOfferStatus(offer) : null;

  return (
    <Card
      ref={rootRef}
      style={rootStyle}
      className={`p-0 shadow-xs transition-shadow hover:shadow-md focus-within:shadow-md ${
        dragging ? "opacity-40" : ""
      } ${overlay ? "rotate-1 shadow-lg" : ""}`}
      onClick={() => onOpen(candidate.id)}
    >
      <CardContent className="space-y-2 p-3">
        <div className="flex items-start justify-between gap-2">
          <div className="min-w-0">
            <button
              type="button"
              className="block max-w-full truncate text-left text-sm font-medium hover:underline focus-visible:underline"
              aria-label={`Open candidate ${candidate.name}`}
              onClick={(e) => {
                e.stopPropagation();
                onOpen(candidate.id);
              }}
            >
              {candidate.name}
            </button>
            <p className="truncate text-xs text-muted-foreground">{candidate.email}</p>
          </div>
          <div className="flex items-center gap-0.5">
            <UserAvatar name={candidate.name} className="h-7 w-7" />
            {dragHandle}
          </div>
        </div>
        <StarRating value={candidate.rating} />
        <p className="truncate text-xs text-muted-foreground">{candidate.jobTitle}</p>
        <div className="flex flex-wrap items-center gap-1.5">
          {candidate.source && <Badge variant="outline" className="text-xs">{sourceLabel}</Badge>}
          {candidate.talentPool && <Badge variant="secondary" className="text-xs">Pool</Badge>}
          {(candidate.tags ?? "").split(",").map((tag) => tag.trim()).filter(Boolean).slice(0, 3).map((tag) => (
            <Badge key={tag} variant="secondary" className="text-xs">{tag}</Badge>
          ))}
          {offerStatus && (
            <Badge variant="outline" className={`text-xs ${statusStyle(offerStatus)}`}>
              Offer: {statusLabel(offerStatus)}
            </Badge>
          )}
        </div>
        <div className="flex items-center justify-between gap-2 pt-0.5">
          <p className="text-xs text-muted-foreground">{timeAgo(candidate.appliedAt)}</p>
          {canWrite && <MoveMenu candidate={candidate} onMove={onMove} />}
        </div>
      </CardContent>
    </Card>
  );
}

function MoveMenu({
  candidate,
  onMove,
}: {
  candidate: CandidateDTO;
  onMove: (candidate: CandidateDTO, stage: string) => void;
}) {
  const next = nextCandidateStages(candidate.stage);
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button
          variant="ghost"
          size="icon"
          className="h-7 w-7"
          aria-label={`Move ${candidate.name} to another stage`}
          onClick={(e) => e.stopPropagation()}
        >
          <MoreHorizontal className="h-4 w-4" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" onClick={(e) => e.stopPropagation()}>
        <DropdownMenuLabel className="text-xs">Move to</DropdownMenuLabel>
        {next.length === 0 ? (
          <DropdownMenuItem disabled>No moves from {statusLabel(candidate.stage)}</DropdownMenuItem>
        ) : (
          next.map((stage) => (
            <DropdownMenuItem key={stage} onSelect={() => onMove(candidate, stage)}>
              {statusLabel(stage)}
            </DropdownMenuItem>
          ))
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

// ---------- List fallback ----------

function CandidateList({
  rows,
  offerByCandidate,
  canWrite,
  moving,
  onOpen,
  onMove,
}: {
  rows: CandidateDTO[];
  offerByCandidate: Map<string, OfferDto>;
  canWrite: boolean;
  moving: boolean;
  onOpen: (id: string) => void;
  onMove: (candidate: CandidateDTO, stage: string) => void;
}) {
  return (
    <div className="overflow-x-auto rounded-lg border border-border/80" aria-busy={moving || undefined}>
      <table className="w-full text-sm">
        <thead className="border-b bg-surface-sunken text-left text-2xs uppercase tracking-wider text-muted-foreground">
          <tr>
            <th scope="col" className="px-3.5 py-2.5 font-semibold">Candidate</th>
            <th scope="col" className="px-3.5 py-2.5 font-semibold">Opening</th>
            <th scope="col" className="px-3.5 py-2.5 font-semibold">Stage</th>
            <th scope="col" className="px-3.5 py-2.5 font-semibold">Tags</th>
            <th scope="col" className="px-3.5 py-2.5 font-semibold">Offer</th>
            <th scope="col" className="px-3.5 py-2.5 font-semibold">Rating</th>
            <th scope="col" className="px-3.5 py-2.5 font-semibold">Applied</th>
            <th scope="col" className="px-3.5 py-2.5 text-right font-semibold"><span className="sr-only">Actions</span></th>
          </tr>
        </thead>
        <tbody className="divide-y divide-border/70">
          {rows.map((candidate) => {
            const offer = offerByCandidate.get(candidate.id);
            return (
              <tr key={candidate.id} className="transition-colors duration-(--motion-duration-fast) hover:bg-muted/35">
                <td className="px-3.5 py-2.5">
                  <button
                    type="button"
                    className="flex items-center gap-2.5 text-left font-medium hover:underline"
                    onClick={() => onOpen(candidate.id)}
                  >
                    <UserAvatar name={candidate.name} className="h-6 w-6" />
                    <span className="min-w-0">
                      <span className="block truncate text-foreground">{candidate.name}</span>
                      <span className="block truncate text-xs font-normal text-muted-foreground">{candidate.email}</span>
                    </span>
                  </button>
                </td>
                <td className="px-3.5 py-2.5 text-muted-foreground">{candidate.jobTitle}</td>
                <td className="px-3.5 py-2.5">
                  <Badge variant="outline" className={statusStyle(candidate.stage)}>
                    {statusLabel(candidate.stage)}
                  </Badge>
                </td>
                <td className="px-3.5 py-2.5">
                  <div className="flex flex-wrap gap-1">
                    {candidate.talentPool && <Badge variant="secondary" className="text-xs">Pool</Badge>}
                    {(candidate.tags ?? "").split(",").map((tag) => tag.trim()).filter(Boolean).map((tag) => (
                      <Badge key={tag} variant="secondary" className="text-xs">{tag}</Badge>
                    ))}
                  </div>
                </td>
                <td className="px-3.5 py-2.5">
                  {offer ? (
                    <Badge variant="outline" className={statusStyle(effectiveOfferStatus(offer))}>
                      {statusLabel(effectiveOfferStatus(offer))}
                    </Badge>
                  ) : (
                    <span className="text-muted-foreground">—</span>
                  )}
                </td>
                <td className="px-3.5 py-2.5"><StarRating value={candidate.rating} /></td>
                <td className="px-3.5 py-2.5 whitespace-nowrap tabular-nums text-muted-foreground">{timeAgo(candidate.appliedAt)}</td>
                <td className="px-3.5 py-2.5 text-right">
                  {canWrite && <MoveMenu candidate={candidate} onMove={onMove} />}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
