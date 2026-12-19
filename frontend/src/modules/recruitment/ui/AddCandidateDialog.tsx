"use client";

// Recruitment — add-candidate dialog, split from RecruitmentPage.tsx.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { JobOpeningDTO } from "@/modules/recruitment/types";
import { MutButton } from "@/components/shared/MutButton";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { SOURCE_OPTIONS } from "./recruitment-constants";
// ---------- Add candidate dialog ----------

export function AddCandidateDialog({
  open,
  jobs,
  defaultJobId,
  canWrite,
  onOpenChange,
}: {
  open: boolean;
  jobs: JobOpeningDTO[];
  defaultJobId: string;
  canWrite: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const qc = useQueryClient();
  // Parent remounts this dialog per open (key prop), so initial state is safe.
  const [form, setForm] = useState({
    jobOpeningId: defaultJobId || jobs[0]?.id || "",
    name: "",
    email: "",
    phone: "",
    source: "none",
    summary: "",
    tags: "",
  });

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/recruitment/candidates", {
        jobOpeningId: form.jobOpeningId,
        name: form.name.trim(),
        email: form.email.trim(),
        ...(form.phone.trim() ? { phone: form.phone.trim() } : {}),
        ...(form.source !== "none" ? { source: form.source } : {}),
        ...(form.summary.trim() ? { summary: form.summary.trim() } : {}),
        ...(form.tags.trim() ? { tags: form.tags.trim() } : {}),
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["recruitment-candidates"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-jobs"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-analytics"] });
      toast.success("Candidate added.", { description: `${form.name.trim()} entered the pipeline in Applied.` });
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
  const emailInvalid = form.email.trim() !== "" && !emailPattern.test(form.email.trim());
  const valid =
    !!form.jobOpeningId &&
    form.name.trim().length >= 2 &&
    emailPattern.test(form.email.trim());

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Add candidate</DialogTitle>
          <DialogDescription>
            Add a person to an opening&apos;s pipeline. They start in the Applied stage.
          </DialogDescription>
        </DialogHeader>
        {!canWrite ? (
          <RestrictedState what="add candidates" />
        ) : (
          <>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1.5 sm:col-span-2">
            <Label id="cand-job-label">
              Job opening <span className="sr-only">required</span>
            </Label>
            <Select
              value={form.jobOpeningId || "none"}
              onValueChange={(v) => setForm((f) => ({ ...f, jobOpeningId: v === "none" ? "" : v }))}
            >
              <SelectTrigger
                id="cand-job"
                aria-labelledby="cand-job-label"
                aria-describedby={jobs.length === 0 ? "cand-job-hint" : undefined}
                className="w-full"
              >
                <SelectValue placeholder="Select an opening" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="none" disabled>Select an opening</SelectItem>
                {jobs.map((j) => (
                  <SelectItem key={j.id} value={j.id}>{j.title}</SelectItem>
                ))}
              </SelectContent>
            </Select>
            {jobs.length === 0 && (
              <p id="cand-job-hint" className="text-xs text-muted-foreground">
                Create a job opening first, then add candidates to it.
              </p>
            )}
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="cand-name">
              Name <span className="sr-only">required</span>
            </Label>
            <Input
              id="cand-name"
              value={form.name}
              autoComplete="name"
              onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
              placeholder="e.g. Ananya Rao"
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="cand-email">
              Email <span className="sr-only">required</span>
            </Label>
            <Input
              id="cand-email"
              type="email"
              inputMode="email"
              autoComplete="email"
              value={form.email}
              aria-invalid={emailInvalid || undefined}
              aria-describedby={emailInvalid ? "cand-email-error" : undefined}
              onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))}
              placeholder="ananya@example.com"
            />
            {emailInvalid && (
              <p id="cand-email-error" className="text-xs text-danger dark:text-danger">
                Enter a valid email address.
              </p>
            )}
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="cand-phone">Phone</Label>
            <Input
              id="cand-phone"
              type="tel"
              inputMode="tel"
              autoComplete="tel"
              value={form.phone}
              onChange={(e) => setForm((f) => ({ ...f, phone: e.target.value }))}
              placeholder="+91 98765 43210"
            />
          </div>
          <div className="space-y-1.5">
            <Label id="cand-source-label">Source</Label>
            <Select value={form.source} onValueChange={(v) => setForm((f) => ({ ...f, source: v }))}>
              <SelectTrigger id="cand-source" aria-labelledby="cand-source-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="none">Not specified</SelectItem>
                {SOURCE_OPTIONS.map((s) => (
                  <SelectItem key={s.value} value={s.value}>{s.label}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="cand-tags">Tags</Label>
            <Input
              id="cand-tags"
              value={form.tags}
              onChange={(e) => setForm((f) => ({ ...f, tags: e.target.value }))}
              placeholder="Comma-separated, e.g. senior, referral, frontend"
            />
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="cand-summary">Summary</Label>
            <Textarea
              id="cand-summary"
              value={form.summary}
              onChange={(e) => setForm((f) => ({ ...f, summary: e.target.value }))}
              rows={3}
              placeholder="Resume highlights, referral context, screening notes…"
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
            Add candidate
          </MutButton>
        </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
