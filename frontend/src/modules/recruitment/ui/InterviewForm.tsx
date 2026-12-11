"use client";

// Recruitment — schedule-interview form (inside the candidate dialog),
// split from RecruitmentPage.tsx.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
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
    interviewer: "",
    locationOrLink: "",
  });

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/recruitment/interviews", {
        candidateId: candidate.id,
        round: form.round.trim(),
        scheduledAt: new Date(form.scheduledAt).toISOString(),
        mode: form.mode,
        interviewer: form.interviewer.trim(),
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

  const valid = form.round.trim().length >= 2 && form.scheduledAt && form.interviewer.trim().length >= 2;

  return (
    <div className="space-y-3 rounded-lg border p-3">
      <p className="text-sm font-medium">Schedule interview</p>
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor="interview-round" className="text-xs text-muted-foreground">Round</Label>
          <Input
            id="interview-round"
            value={form.round}
            onChange={(e) => setForm((f) => ({ ...f, round: e.target.value }))}
            placeholder="Technical Round 1"
          />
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
          <Label htmlFor="interview-interviewer" className="text-xs text-muted-foreground">Interviewer</Label>
          <Input
            id="interview-interviewer"
            value={form.interviewer}
            onChange={(e) => setForm((f) => ({ ...f, interviewer: e.target.value }))}
            placeholder="e.g. Priya Nair"
          />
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
