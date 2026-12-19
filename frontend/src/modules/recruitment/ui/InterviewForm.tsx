"use client";

// Recruitment — schedule-interview form (inside the candidate dialog),
// split from RecruitmentPage.tsx. The panel is captured as a list and stored
// in the interview's free-text interviewer field (comma-separated), so the
// backend contract is unchanged; feedback stays per interview round.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { statusLabel } from "@/shared/utils/format";
import type { CandidateDTO } from "@/modules/recruitment/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { INTERVIEW_MODES } from "./recruitment-constants";
export function InterviewForm({ candidate, onDone }: { candidate: CandidateDTO; onDone: () => void }) {
  const qc = useQueryClient();
  const [form, setForm] = useState({
    round: "",
    scheduledAt: "",
    mode: "VIDEO",
    locationOrLink: "",
  });
  const [interviewers, setInterviewers] = useState<string[]>([]);
  const [interviewerDraft, setInterviewerDraft] = useState("");

  const addInterviewer = () => {
    const name = interviewerDraft.trim();
    if (name.length < 2 || interviewers.includes(name)) return;
    setInterviewers((current) => [...current, name]);
    setInterviewerDraft("");
  };

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/recruitment/interviews", {
        candidateId: candidate.id,
        round: form.round.trim(),
        scheduledAt: new Date(form.scheduledAt).toISOString(),
        mode: form.mode,
        // Panel stored in the existing free-text column: "Asha Rao, Vikram Shah".
        interviewer: interviewers.join(", "),
        ...(form.locationOrLink.trim() ? { locationOrLink: form.locationOrLink.trim() } : {}),
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["recruitment-interviews"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-analytics"] });
      toast.success(`Interview scheduled with ${candidate.name}.`);
      onDone();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid = form.round.trim().length >= 2 && form.scheduledAt && interviewers.length > 0;
  const roundInvalid = form.round.trim().length > 0 && form.round.trim().length < 2;
  const interviewerInvalid = interviewerDraft.trim().length > 0 && interviewerDraft.trim().length < 2;

  return (
    <div className="space-y-3 rounded-lg border p-3">
      <h3 className="text-sm font-medium" role="heading">Schedule interview</h3>
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor="interview-round" className="text-xs text-muted-foreground">Round</Label>
          <Input
            id="interview-round"
            value={form.round}
            onChange={(e) => setForm((f) => ({ ...f, round: e.target.value }))}
            aria-invalid={roundInvalid || undefined}
            aria-describedby={roundInvalid ? "interview-round-error" : undefined}
            placeholder="Technical Round 1"
          />
          {roundInvalid && (
            <p className="text-xs text-danger dark:text-danger" id="interview-round-error">
              Round must be at least 2 characters.
            </p>
          )}
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="interview-when" className="text-xs text-muted-foreground">When</Label>
          <Input
            id="interview-when"
            type="datetime-local"
            value={form.scheduledAt}
            onChange={(e) => setForm((f) => ({ ...f, scheduledAt: e.target.value }))}
          />
        </div>
        <div className="space-y-1.5">
          <Label id="interview-mode-label" className="text-xs text-muted-foreground">Mode</Label>
          <Select value={form.mode} onValueChange={(v) => setForm((f) => ({ ...f, mode: v }))}>
            <SelectTrigger id="interview-mode" aria-labelledby="interview-mode-label" className="w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              {INTERVIEW_MODES.map((m) => (
                <SelectItem key={m} value={m}>{statusLabel(m)}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="interview-interviewer" className="text-xs text-muted-foreground">Interviewers (panel)</Label>
          <div className="flex gap-2">
            <Input
              id="interview-interviewer"
              value={interviewerDraft}
              onChange={(e) => setInterviewerDraft(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  addInterviewer();
                }
              }}
              aria-invalid={interviewerInvalid || undefined}
              aria-describedby={interviewerInvalid ? "interview-interviewer-error" : undefined}
              placeholder="e.g. Priya Nair"
            />
            <Button
              type="button"
              variant="outline"
              onClick={addInterviewer}
              disabled={interviewerDraft.trim().length < 2}
            >
              Add
            </Button>
          </div>
          {interviewers.length > 0 && (
            <ul className="flex flex-wrap gap-1.5" aria-label="Interview panel members">
              {interviewers.map((name) => (
                <li key={name} className="flex items-center gap-1 rounded-full border bg-muted/40 py-0.5 pl-2.5 pr-1 text-xs">
                  {name}
                  <button
                    type="button"
                    className="rounded-full p-0.5 hover:bg-muted"
                    aria-label={`Remove ${name} from the panel`}
                    onClick={() => setInterviewers((current) => current.filter((n) => n !== name))}
                  >
                    <X className="h-3 w-3" />
                  </button>
                </li>
              ))}
            </ul>
          )}
          <p className="text-xs text-muted-foreground">
            Panel members are stored on the interview round; recruitment writers are notified when it is scheduled.
            Automated reminders are not sent yet.
          </p>
          {interviewerInvalid && (
            <p className="text-xs text-danger dark:text-danger" id="interview-interviewer-error">
              Interviewer must be at least 2 characters.
            </p>
          )}
        </div>
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="interview-location" className="text-xs text-muted-foreground">Location or link</Label>
          <Input
            id="interview-location"
            value={form.locationOrLink}
            onChange={(e) => setForm((f) => ({ ...f, locationOrLink: e.target.value }))}
            placeholder="Meeting link or office location"
          />
        </div>
      </div>
      <div className="flex justify-end gap-2">
        <Button variant="ghost" size="sm" onClick={onDone}>Cancel</Button>
        <MutButton size="sm" loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
          Schedule
        </MutButton>
      </div>
    </div>
  );
}
