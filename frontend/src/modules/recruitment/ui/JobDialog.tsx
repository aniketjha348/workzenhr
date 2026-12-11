"use client";

// Recruitment — job opening create/edit dialog, split from
// RecruitmentPage.tsx.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { statusLabel } from "@/shared/utils/format";
import type { JobOpeningDTO } from "@/modules/recruitment/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { EMPLOYMENT_TYPES, WORK_MODES } from "./recruitment-constants";
// ---------- Job create/edit dialog ----------

export function JobDialog({ open, job, onOpenChange }: { open: boolean; job: JobOpeningDTO | null; onOpenChange: (open: boolean) => void }) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  // Parent remounts this dialog per job (key prop), so initial state is safe.
  const [form, setForm] = useState({
    title: job?.title ?? "",
    departmentId: job?.departmentId ?? "",
    location: job?.location ?? "",
    employmentType: job?.employmentType ?? "FULL_TIME",
    workMode: job?.workMode ?? "ONSITE",
    openings: String(job?.openings ?? 1),
    minSalary: job?.minSalary != null ? String(job.minSalary) : "",
    maxSalary: job?.maxSalary != null ? String(job.maxSalary) : "",
    description: job?.description ?? "",
  });

  const departmentsQ = useQuery({
    queryKey: ["departments"],
    queryFn: () => api.get<{ departments: { id: string; name: string }[] }>("/api/v1/tenant/organization"),
    enabled: open && hasPerm(permissions, "org:read"),
  });

  const mutation = useMutation({
    mutationFn: () => {
      const body: Record<string, unknown> = {
        title: form.title.trim(),
        employmentType: form.employmentType,
        workMode: form.workMode,
        openings: Math.max(1, Number(form.openings) || 1),
      };
      // Create omits empty optional fields; edit clears them explicitly (PATCH accepts null).
      const optional: Record<string, unknown> = {
        departmentId: form.departmentId || null,
        location: form.location.trim() || null,
        minSalary: form.minSalary ? Number(form.minSalary) : null,
        maxSalary: form.maxSalary ? Number(form.maxSalary) : null,
        description: form.description.trim() || null,
      };
      for (const [key, value] of Object.entries(optional)) {
        if (value !== null) body[key] = value;
        else if (job) body[key] = null;
      }
      return job
        ? api.patch(`/api/v1/tenant/recruitment/jobs/${job.id}`, body)
        : api.post("/api/v1/tenant/recruitment/jobs", body);
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["recruitment-jobs"] });
      await qc.invalidateQueries({ queryKey: ["recruitment-analytics"] });
      toast.success(job ? "Opening updated." : "Opening created.");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid = form.title.trim().length >= 3 && Number(form.openings) >= 1;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{job ? "Edit opening" : "New opening"}</DialogTitle>
          <DialogDescription>
            {job ? "Update the details of this job opening." : "Publish a new role to start accepting candidates."}
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="job-title">Title</Label>
            <Input id="job-title" value={form.title} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} placeholder="e.g. Senior Backend Engineer" />
          </div>
          <div className="space-y-1.5">
            <Label id="job-department-label">Department</Label>
            <Select value={form.departmentId || "none"} onValueChange={(v) => setForm((f) => ({ ...f, departmentId: v === "none" ? "" : v }))}>
              <SelectTrigger id="job-department" aria-labelledby="job-department-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="none">Unassigned</SelectItem>
                {(departmentsQ.data?.departments ?? []).map((d) => (
                  <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="job-location">Location</Label>
            <Input id="job-location" value={form.location} onChange={(e) => setForm((f) => ({ ...f, location: e.target.value }))} placeholder="e.g. Pune (Baner)" />
          </div>
          <div className="space-y-1.5">
            <Label id="job-employment-type-label">Employment type</Label>
            <Select value={form.employmentType} onValueChange={(v) => setForm((f) => ({ ...f, employmentType: v }))}>
              <SelectTrigger id="job-employment-type" aria-labelledby="job-employment-type-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {EMPLOYMENT_TYPES.map((t) => (
                  <SelectItem key={t} value={t}>{statusLabel(t)}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label id="job-work-mode-label">Work mode</Label>
            <Select value={form.workMode} onValueChange={(v) => setForm((f) => ({ ...f, workMode: v }))}>
              <SelectTrigger id="job-work-mode" aria-labelledby="job-work-mode-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {WORK_MODES.map((m) => (
                  <SelectItem key={m} value={m}>{statusLabel(m)}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="job-openings">Openings</Label>
            <Input id="job-openings" type="number" min={1} value={form.openings} onChange={(e) => setForm((f) => ({ ...f, openings: e.target.value }))} />
          </div>
          <div className="space-y-1.5">
            <Label id="job-salary-range-label" className="text-xs text-muted-foreground">Salary range (₹ / month)</Label>
            <div role="group" aria-labelledby="job-salary-range-label" className="flex items-center gap-2">
              <Input type="number" min={0} value={form.minSalary} onChange={(e) => setForm((f) => ({ ...f, minSalary: e.target.value }))} placeholder="Min" aria-label="Minimum salary" />
              <span className="text-xs text-muted-foreground">to</span>
              <Input type="number" min={0} value={form.maxSalary} onChange={(e) => setForm((f) => ({ ...f, maxSalary: e.target.value }))} placeholder="Max" aria-label="Maximum salary" />
            </div>
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="job-description">Description</Label>
            <Textarea id="job-description" value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} rows={3} placeholder="What the role involves, must-haves, nice-to-haves…" />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
            {job ? "Save changes" : "Create opening"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
