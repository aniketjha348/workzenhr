"use client";

// Recruitment — candidate detail dialog, split from
// RecruitmentPage.tsx. Stage/rating/notes edits plus the nested
// schedule-interview form.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { CalendarClock } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { nextCandidateStages } from "@/modules/recruitment/services/recruitment-logic";
import { fmtDateTime, statusLabel, timeAgo } from "@/shared/utils/format";
import type { CandidateDTO } from "@/modules/recruitment/types";
import { MutButton } from "@/components/shared/MutButton";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { StarRating } from "@/modules/performance/ui/StarRating";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { SOURCE_OPTIONS } from "./recruitment-constants";
import { InterviewForm } from "./InterviewForm";
// ---------- Candidate dialog ----------

export function CandidateDialog({ candidate, canWrite, onClose }: { candidate: CandidateDTO; canWrite: boolean; onClose: () => void }) {
  const qc = useQueryClient();
  const [stage, setStage] = useState(candidate.stage);
  const [notes, setNotes] = useState(candidate.notes ?? "");
  const [createEmployee, setCreateEmployee] = useState(false);
  const [showInterviewForm, setShowInterviewForm] = useState(false);

  const patchMutation = useMutation({
    mutationFn: (body: Record<string, unknown>) =>
      api.patch<{ candidate: CandidateDTO; employeeId?: string }>(`/api/v1/tenant/recruitment/candidates/${candidate.id}`, body),
    onSuccess: async (result, vars) => {
      await qc.invalidateQueries({ queryKey: ["recruitment-candidates"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-jobs"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-analytics"] });
      if (result.employeeId) {
        let code = "";
        try {
          const emp = await api.get<{ employee: { employeeCode: string } }>(`/api/v1/tenant/employees/${result.employeeId}`);
          code = emp.employee.employeeCode;
        } catch {
          /* code is cosmetic in the toast */
        }
        toast.success(`Employee record ${code ? `${code} ` : ""}created for ${candidate.name}`, {
          description: "The new hire has been added to the employee directory.",
        });
        onClose();
        return;
      }
      if (vars.notes !== undefined) toast.success("Notes saved.");
      else if (vars.rating !== undefined) toast.success("Rating updated.");
      else if (vars.stage !== undefined) toast.success(`${candidate.name} moved to ${statusLabel(result.candidate.stage)}.`);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const movingToHired = stage === "HIRED" && candidate.stage !== "HIRED";
  const stageDirty = stage !== candidate.stage;

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <UserAvatar name={candidate.name} />
            <span className="truncate">{candidate.name}</span>
          </DialogTitle>
          <DialogDescription>
            Applied for <span className="font-medium text-foreground">{candidate.jobTitle}</span> · {timeAgo(candidate.appliedAt)}
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="grid gap-3 rounded-lg border p-3 text-sm sm:grid-cols-2">
            <Detail label="Email" value={candidate.email} />
            <Detail label="Phone" value={candidate.phone ?? "—"} />
            <Detail label="Source" value={SOURCE_OPTIONS.find((s) => s.value === candidate.source)?.label ?? statusLabel(candidate.source)} />
            <Detail label="Applied" value={fmtDateTime(candidate.appliedAt)} />
            {candidate.summary && (
              <div className="sm:col-span-2">
                <p className="text-xs font-medium text-muted-foreground">Summary</p>
                <p className="mt-0.5">{candidate.summary}</p>
              </div>
            )}
          </div>

          {canWrite ? (
            <div className="space-y-4">
              <div className="space-y-1.5">
                <Label id="candidate-stage-label" className="text-xs text-muted-foreground">Stage</Label>
                <Select value={stage} onValueChange={setStage}>
                  <SelectTrigger id="candidate-stage" aria-labelledby="candidate-stage-label" className="w-full">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    {[candidate.stage, ...nextCandidateStages(candidate.stage)].map((s) => (
                      <SelectItem key={s} value={s}>{statusLabel(s)}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>

              {movingToHired && (
                <label className="flex cursor-pointer items-start gap-2 rounded-lg border border-success/25 bg-success-subtle p-3 text-sm dark:border-success/25 dark:bg-success-subtle">
                  <input
                    type="checkbox"
                    checked={createEmployee}
                    onChange={(e) => setCreateEmployee(e.target.checked)}
                    className="mt-0.5 h-4 w-4 accent-primary"
                  />
                  <span>
                    <span className="font-medium">Also create employee record</span>
                    <span className="block text-xs text-muted-foreground">
                      Adds {candidate.name.split(" ")[0]} to the employee directory with the next available employee code.
                    </span>
                  </span>
                </label>
              )}

              {(stageDirty || movingToHired) && (
                <div className="flex justify-end">
                  <MutButton
                    loading={patchMutation.isPending}
                    onClick={() => patchMutation.mutate({ stage, ...(movingToHired && createEmployee ? { createEmployee: true } : {}) })}
                  >
                    Move to {statusLabel(stage)}
                  </MutButton>
                </div>
              )}

              <div className="space-y-1.5">
                <Label id="candidate-rating-label" className="text-xs text-muted-foreground">Rating</Label>
                <div role="group" aria-labelledby="candidate-rating-label" className="flex h-9 items-center">
                  <StarRating
                    value={candidate.rating}
                    size="md"
                    onChange={(v) => patchMutation.mutate({ rating: v })}
                  />
                  {candidate.rating && <span className="ml-2 text-sm text-muted-foreground">{candidate.rating} / 5</span>}
                </div>
              </div>

              <div className="space-y-1.5">
                <Label htmlFor="candidate-notes" className="text-xs text-muted-foreground">Notes</Label>
                <Textarea
                  id="candidate-notes"
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                  placeholder="Internal notes about this candidate…"
                  rows={3}
                />
                <div className="flex justify-end">
                  <MutButton
                    variant="outline"
                    size="sm"
                    loading={patchMutation.isPending}
                    disabled={notes === (candidate.notes ?? "")}
                    onClick={() => patchMutation.mutate({ notes: notes.trim() || null })}
                  >
                    Save notes
                  </MutButton>
                </div>
              </div>

              {!showInterviewForm ? (
                <Button variant="outline" className="w-full" onClick={() => setShowInterviewForm(true)}>
                  <CalendarClock className="mr-2 h-4 w-4" /> Schedule interview
                </Button>
              ) : (
                <InterviewForm
                  candidate={candidate}
                  onDone={() => {
                    setShowInterviewForm(false);
                    onClose();
                  }}
                />
              )}
            </div>
          ) : (
            <div className="space-y-3">
              <div className="flex items-center gap-2">
                <span className="text-xs font-medium text-muted-foreground">Rating</span>
                <StarRating value={candidate.rating} />
              </div>
              {candidate.notes && (
                <div className="rounded-lg border p-3 text-sm">
                  <p className="text-xs font-medium text-muted-foreground">Notes</p>
                  <p className="mt-1 whitespace-pre-line">{candidate.notes}</p>
                </div>
              )}
            </div>
          )}
        </div>
      </DialogContent>
    </Dialog>
  );
}
function Detail({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <p className="text-xs font-medium text-muted-foreground">{label}</p>
      <p className="mt-0.5 truncate" title={value}>{value}</p>
    </div>
  );
}
