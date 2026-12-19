"use client";

// Recruitment — candidate detail dialog, split from
// RecruitmentPage.tsx. Stage/rating/notes edits, the offer trail (lifecycle
// offers linked by candidateRef), the hire handoff into preboarding and the
// nested schedule-interview form.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { CalendarClock, Download, FileText, UserCheck } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { nextCandidateStages } from "@/modules/recruitment/services/recruitment-logic";
import { fmtDateTime, statusLabel, timeAgo } from "@/shared/utils/format";
import type { CandidateDTO, JobOpeningDTO } from "@/modules/recruitment/types";
import type { OfferDto } from "@/modules/lifecycle/ui/lifecycle-v14-types";
import { MutButton } from "@/components/shared/MutButton";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { StarRating } from "@/modules/performance/ui/StarRating";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { SOURCE_OPTIONS } from "./recruitment-constants";
import { InterviewForm } from "./InterviewForm";
import { HireHandoffDialog } from "./HireHandoffDialog";
import { OffersSection, offersForCandidate } from "./offer-trail";
// ---------- Candidate dialog ----------

export function CandidateDialog({
  candidate,
  job,
  offers,
  initialStage,
  canWrite,
  onClose,
}: {
  candidate: CandidateDTO;
  job?: JobOpeningDTO | null;
  offers?: OfferDto[];
  /** Intent carried from a board drop (e.g. HIRED opens the handoff). */
  initialStage?: string | null;
  canWrite: boolean;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canManageOffers = hasPerm(permissions, "lifecycle:manage");
  const canUploadResume = hasPerm(permissions, "documents:write");
  const [stage, setStage] = useState(initialStage ?? candidate.stage);
  const [notes, setNotes] = useState(candidate.notes ?? "");
  const [tags, setTags] = useState(candidate.tags ?? "");
  const [handoffOpen, setHandoffOpen] = useState(initialStage === "HIRED" && candidate.stage !== "HIRED");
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
      else if (vars.tags !== undefined) toast.success("Tags saved.");
      else if (vars.talentPool !== undefined) {
        toast.success(vars.talentPool ? "Added to the talent pool." : "Removed from the talent pool.");
      } else if (vars.stage !== undefined) toast.success(`${candidate.name} moved to ${statusLabel(result.candidate.stage)}.`);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Resume file: uploaded to the documents module (HR visibility, its own
  // access trail), then linked here by document id. The candidate record
  // never stores the bytes.
  const resumeMutation = useMutation({
    mutationFn: async (file: File) => {
      const formData = new FormData();
      formData.append("file", file);
      formData.append("name", `Resume - ${candidate.name}`.slice(0, 160));
      formData.append("category", "OTHER");
      formData.append("visibility", "HR");
      const document = await api.postForm<{ id: string }>("/api/v1/tenant/documents", formData);
      return api.patch(`/api/v1/tenant/recruitment/candidates/${candidate.id}`, {
        resumeDocumentId: document.id,
      });
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["recruitment-candidates"] });
      toast.success("Resume attached.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const clearResumeMutation = useMutation({
    mutationFn: () =>
      api.patch(`/api/v1/tenant/recruitment/candidates/${candidate.id}`, { resumeDocumentId: "" }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["recruitment-candidates"] });
      toast.success("Resume link removed (the file stays in Documents).");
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
                <div className="space-y-2 rounded-lg border border-success/25 bg-success-subtle p-3 text-sm dark:border-success/25 dark:bg-success-subtle">
                  <p className="flex items-center gap-1.5 font-medium">
                    <UserCheck className="h-4 w-4" /> Hiring is a handoff, not just a stage
                  </p>
                  <p className="text-xs text-muted-foreground">
                    Start preboarding with the opening&apos;s department and manager prefilled, or create the
                    employee record directly. The candidate moves to Hired when the handoff succeeds.
                  </p>
                  <Button size="sm" onClick={() => setHandoffOpen(true)}>
                    Continue hire setup…
                  </Button>
                </div>
              )}

              {stageDirty && !movingToHired && (
                <div className="flex justify-end">
                  <MutButton
                    loading={patchMutation.isPending}
                    onClick={() => patchMutation.mutate({ stage })}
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

              <div className="space-y-1.5">
                <Label htmlFor="candidate-tags" className="text-xs text-muted-foreground">Tags</Label>
                <div className="flex gap-2">
                  <Input
                    id="candidate-tags"
                    value={tags}
                    onChange={(e) => setTags(e.target.value)}
                    placeholder="Comma-separated, e.g. senior, referral"
                  />
                  <MutButton
                    variant="outline"
                    size="sm"
                    loading={patchMutation.isPending}
                    disabled={tags === (candidate.tags ?? "")}
                    onClick={() => patchMutation.mutate({ tags: tags.trim() || null })}
                  >
                    Save
                  </MutButton>
                </div>
                <label className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    className="h-4 w-4 accent-primary"
                    checked={candidate.talentPool ?? false}
                    onChange={(e) => patchMutation.mutate({ talentPool: e.target.checked })}
                  />
                  Keep in talent pool
                  <span className="text-xs text-muted-foreground">(discoverable after this opening closes)</span>
                </label>
              </div>

              <div className="space-y-1.5">
                <Label htmlFor="candidate-resume" className="text-xs text-muted-foreground">Resume</Label>
                {candidate.resumeDocumentId ? (
                  <div className="flex flex-wrap items-center gap-2 rounded-md border p-2 text-sm">
                    <FileText className="h-4 w-4 shrink-0 text-muted-foreground" />
                    <span className="min-w-0 flex-1 truncate">Resume on file</span>
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => {
                        void api
                          .download(
                            `/api/v1/tenant/documents/${candidate.resumeDocumentId}/download`,
                            `${candidate.name}-resume`
                          )
                          .catch((err: unknown) =>
                            toast.error(err instanceof Error ? err.message : "Download failed.")
                          );
                      }}
                    >
                      <Download className="mr-1 h-3.5 w-3.5" /> Download
                    </Button>
                    {canUploadResume && (
                      <Button
                        variant="ghost"
                        size="sm"
                        disabled={clearResumeMutation.isPending}
                        onClick={() => clearResumeMutation.mutate()}
                      >
                        Remove
                      </Button>
                    )}
                  </div>
                ) : (
                  <p className="text-xs text-muted-foreground">No resume attached.</p>
                )}
                {canUploadResume && (
                  <>
                    <Input
                      id="candidate-resume"
                      type="file"
                      accept=".pdf,.doc,.docx,.txt,.rtf"
                      disabled={resumeMutation.isPending}
                      onChange={(e) => {
                        const file = e.target.files?.[0];
                        if (!file) return;
                        if (file.size > 5 * 1024 * 1024) {
                          toast.error("Documents are limited to 5 MB.");
                          e.target.value = "";
                          return;
                        }
                        resumeMutation.mutate(file);
                        e.target.value = "";
                      }}
                    />
                    <p className="text-xs text-muted-foreground">
                      Stored in Documents with HR visibility (5 MB max); access is logged there.
                    </p>
                  </>
                )}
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
              {candidate.resumeDocumentId && (
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => {
                    void api
                      .download(
                        `/api/v1/tenant/documents/${candidate.resumeDocumentId}/download`,
                        `${candidate.name}-resume`
                      )
                      .catch((err: unknown) =>
                        toast.error(err instanceof Error ? err.message : "Download failed.")
                      );
                  }}
                >
                  <Download className="mr-1 h-3.5 w-3.5" /> Download resume
                </Button>
              )}
            </div>
          )}

          <OffersSection
            candidate={candidate}
            jobTitle={job?.title ?? candidate.jobTitle}
            offers={offers}
            canManage={canManageOffers}
          />

          <p className="text-xs text-muted-foreground">
            Retention: this candidate record holds personal data. It is kept with the opening and is not
            auto-archived yet; remove it on request through your HR data-protection process.
          </p>
        </div>
      </DialogContent>

      <HireHandoffDialog
        candidate={candidate}
        job={job ?? null}
        joiningDate={offersForCandidate(offers, candidate.id).find((offer) => offer.joiningDate)?.joiningDate ?? ""}
        open={handoffOpen}
        onOpenChange={setHandoffOpen}
        onDone={() => {
          setHandoffOpen(false);
          onClose();
        }}
      />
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
