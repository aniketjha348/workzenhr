"use client";

// Recruitment — Openings tab + job card, split from
// RecruitmentPage.tsx.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Briefcase, MapPin, MoreVertical, Pencil, Plus, Users2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, inr, statusLabel } from "@/shared/utils/format";
import type { JobOpeningDTO } from "@/modules/recruitment/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel, DropdownMenuSeparator, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Skeleton } from "@/components/ui/skeleton";
// ---------- Openings ----------

export function OpeningsTab({
  loading,
  error,
  jobs,
  canWrite,
  onEdit,
  onCreate,
  onViewCandidates,
}: {
  loading?: boolean;
  error?: string;
  jobs: JobOpeningDTO[];
  canWrite: boolean;
  onEdit: (job: JobOpeningDTO) => void;
  onCreate: () => void;
  onViewCandidates: (jobId: string) => void;
}) {
  const [statusFilter, setStatusFilter] = useState("ALL");

  const filtered = jobs.filter((j) => statusFilter === "ALL" || j.status === statusFilter);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <FilterSelect
          label="Status"
          value={statusFilter}
          onChange={setStatusFilter}
          placeholder="All statuses"
          options={[
            { value: "OPEN", label: "Open" },
            { value: "ON_HOLD", label: "On hold" },
            { value: "CLOSED", label: "Closed" },
          ]}
        />
        {canWrite && (
          <Button onClick={onCreate}>
            <Plus className="mr-1.5 h-4 w-4" /> New opening
          </Button>
        )}
      </div>

      {error ? (
        <InlineErrorMessage message={error} />
      ) : loading ? (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 6 }).map((_, i) => (
            <Skeleton key={i} className="h-52 w-full rounded-lg" />
          ))}
        </div>
      ) : filtered.length === 0 ? (
        <EmptyState
          icon={Briefcase}
          title={jobs.length === 0 ? "No job openings yet" : "No openings match this filter"}
          description={jobs.length === 0 ? "Create your first opening to start building a pipeline." : "Try a different status filter."}
          action={jobs.length === 0 && canWrite ? <Button onClick={onCreate}><Plus className="mr-1.5 h-4 w-4" /> New opening</Button> : undefined}
        />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {filtered.map((job) => (
            <JobCard
              key={job.id}
              job={job}
              canWrite={canWrite}
              onEdit={() => onEdit(job)}
              onViewCandidates={() => onViewCandidates(job.id)}
            />
          ))}
        </div>
      )}
    </div>
  );
}

function JobCard({ job, canWrite, onEdit, onViewCandidates }: { job: JobOpeningDTO; canWrite: boolean; onEdit: () => void; onViewCandidates: () => void }) {
  const qc = useQueryClient();

  const statusMutation = useMutation({
    mutationFn: (status: string) => api.patch(`/api/v1/tenant/recruitment/jobs/${job.id}`, { status }),
    onSuccess: async (_result, status) => {
      await qc.invalidateQueries({ queryKey: ["recruitment-jobs"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-analytics"] });
      toast.success(`"${job.title}" is now ${statusLabel(status)}.`);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Card className="flex flex-col shadow-xs">
      <CardContent className="flex flex-1 flex-col gap-3 p-4">
        <div className="flex items-start justify-between gap-2">
          <div className="min-w-0">
            <p className="truncate font-semibold">{job.title}</p>
            <p className="mt-0.5 text-xs text-muted-foreground">Posted {fmtDate(job.postedAt)}</p>
          </div>
          <StatusBadge value={job.status} />
        </div>

        <div className="flex flex-wrap gap-1.5">
          {job.departmentName && <Badge variant="outline" className="text-xs">{job.departmentName}</Badge>}
          <Badge variant="outline" className="text-xs">{statusLabel(job.workMode)}</Badge>
          <Badge variant="outline" className="text-xs">{statusLabel(job.employmentType)}</Badge>
        </div>

        <div className="space-y-1 text-xs text-muted-foreground">
          {job.location && (
            <p className="flex items-center gap-1.5">
              <MapPin className="h-3.5 w-3.5 shrink-0" /> {job.location}
            </p>
          )}
          <p className="flex items-center gap-1.5">
            <Users2 className="h-3.5 w-3.5 shrink-0" />
            {job.openings} opening{job.openings === 1 ? "" : "s"}
            {job.totalCandidates !== undefined && ` · ${job.totalCandidates} candidate${job.totalCandidates === 1 ? "" : "s"}`}
          </p>
          <p className="flex items-center gap-1.5">
            <Briefcase className="h-3.5 w-3.5 shrink-0" />
            {job.minSalary || job.maxSalary
              ? `${inr(job.minSalary, { compact: true })} – ${inr(job.maxSalary, { compact: true })} / mo`
              : "Salary not disclosed"}
          </p>
        </div>

        {job.description && <p className="line-clamp-2 text-xs text-muted-foreground">{job.description}</p>}

        <div className="mt-auto flex items-center justify-between border-t pt-3">
          <button
            onClick={onViewCandidates}
            className="text-xs font-medium text-primary hover:underline"
          >
            View candidates
          </button>
          {canWrite && (
            <div className="flex items-center">
              <Button variant="ghost" size="icon" className="h-8 w-8" onClick={onEdit} aria-label="Edit opening">
                <Pencil className="h-3.5 w-3.5" />
              </Button>
              <DropdownMenu>
                <DropdownMenuTrigger asChild>
                  <Button variant="ghost" size="icon" className="h-8 w-8" aria-label="Opening actions">
                    <MoreVertical className="h-4 w-4" />
                  </Button>
                </DropdownMenuTrigger>
                <DropdownMenuContent align="end" className="w-44">
                  <DropdownMenuLabel className="text-xs">Set status</DropdownMenuLabel>
                  {(["OPEN", "ON_HOLD", "CLOSED"] as const).map((s) => (
                    <DropdownMenuItem
                      key={s}
                      disabled={job.status === s}
                      onClick={() => statusMutation.mutate(s)}
                    >
                      {statusLabel(s)}
                    </DropdownMenuItem>
                  ))}
                </DropdownMenuContent>
              </DropdownMenu>
            </div>
          )}
        </div>
      </CardContent>
    </Card>
  );
}
