"use client";

// Performance (issue #113) — launch a review cycle from an appraisal
// template: name, period, due dates and the participant/manager list.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Trash2, UserPlus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { AppraisalTemplateDTO, ReviewCycleDetailDTO } from "@/modules/performance/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { FormDialog } from "@/components/shared/FormDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";

interface ParticipantDraft {
  employeeId: string;
  reviewerId: string;
}

export function CreateCycleDialog({ open, onOpenChange }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const qc = useQueryClient();
  const initialForm = {
    name: "",
    templateId: "",
    periodStart: "",
    periodEnd: "",
    selfDueDate: "",
    managerDueDate: "",
    shareDueDate: "",
    acknowledgeDueDate: "",
  };
  const [form, setForm] = useState(initialForm);
  const [participants, setParticipants] = useState<ParticipantDraft[]>([]);
  const [draft, setDraft] = useState<ParticipantDraft>({ employeeId: "", reviewerId: "" });
  const [baseline] = useState(() => JSON.stringify(initialForm));
  const dirty = JSON.stringify(form) !== baseline || participants.length > 0;

  const templatesQ = useQuery({
    queryKey: ["performance-templates"],
    queryFn: () => api.get<AppraisalTemplateDTO[]>("/api/v1/tenant/performance/templates"),
    enabled: open,
  });
  const employeesQ = useEmployeeOptions({ status: "ACTIVE", enabled: open });
  const templates = (templatesQ.data ?? []).filter((t) => t.status === "ACTIVE");
  const employees = employeesQ.data ?? [];

  const mutation = useMutation({
    mutationFn: () => api.post<ReviewCycleDetailDTO>("/api/v1/tenant/performance/cycles", {
      name: form.name.trim(),
      templateId: form.templateId,
      periodStart: form.periodStart,
      periodEnd: form.periodEnd,
      participants,
      ...(form.selfDueDate ? { selfDueDate: form.selfDueDate } : {}),
      ...(form.managerDueDate ? { managerDueDate: form.managerDueDate } : {}),
      ...(form.shareDueDate ? { shareDueDate: form.shareDueDate } : {}),
      ...(form.acknowledgeDueDate ? { acknowledgeDueDate: form.acknowledgeDueDate } : {}),
    }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-cycles"] });
      toast.success("Review cycle launched.");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const periodInvalid = Boolean(form.periodStart && form.periodEnd && form.periodEnd < form.periodStart);
  const valid = form.name.trim().length >= 2 && form.templateId !== ""
    && form.periodStart !== "" && form.periodEnd !== "" && !periodInvalid && participants.length > 0;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="New review cycle"
      description="Launch a stage-based cycle (self → manager → calibration → share → acknowledge)."
      maxWidth="xl"
      dirty={dirty}
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => { if (valid) mutation.mutate(); }}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="perf-cycle-name">Cycle name</Label>
          <Input id="perf-cycle-name" value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} placeholder="e.g. FY26 Annual Review" />
        </div>
        <div className="space-y-1.5 sm:col-span-2">
          <Label id="perf-cycle-template-label">Appraisal template</Label>
          <Select value={form.templateId} onValueChange={(v) => setForm((f) => ({ ...f, templateId: v }))}>
            <SelectTrigger aria-labelledby="perf-cycle-template-label"><SelectValue placeholder="Select a template" /></SelectTrigger>
            <SelectContent>
              {templates.map((template) => (
                <SelectItem key={template.id} value={template.id}>
                  {template.name} · 1–{template.ratingScaleMax}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          {templatesQ.isLoading ? (
            <p className="text-xs text-muted-foreground">Loading templates…</p>
          ) : templatesQ.error ? (
            <InlineErrorMessage message={templatesQ.error.message} error={templatesQ.error} onRetry={() => void templatesQ.refetch()} />
          ) : templates.length === 0 ? (
            <p className="text-xs text-muted-foreground">No active template yet — create one in the Templates builder first.</p>
          ) : null}
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="perf-cycle-period-start">Period start</Label>
          <Input id="perf-cycle-period-start" type="date" value={form.periodStart} onChange={(e) => setForm((f) => ({ ...f, periodStart: e.target.value }))} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="perf-cycle-period-end">Period end</Label>
          <Input id="perf-cycle-period-end" type="date" value={form.periodEnd} aria-invalid={periodInvalid || undefined} aria-describedby="perf-cycle-period-end-hint" onChange={(e) => setForm((f) => ({ ...f, periodEnd: e.target.value }))} />
          <p id="perf-cycle-period-end-hint" className={periodInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>Period end must be on or after period start.</p>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="perf-cycle-self-due">Self assessment due</Label>
          <Input id="perf-cycle-self-due" type="date" value={form.selfDueDate} onChange={(e) => setForm((f) => ({ ...f, selfDueDate: e.target.value }))} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="perf-cycle-manager-due">Manager review due</Label>
          <Input id="perf-cycle-manager-due" type="date" value={form.managerDueDate} onChange={(e) => setForm((f) => ({ ...f, managerDueDate: e.target.value }))} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="perf-cycle-share-due">Share due</Label>
          <Input id="perf-cycle-share-due" type="date" value={form.shareDueDate} onChange={(e) => setForm((f) => ({ ...f, shareDueDate: e.target.value }))} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="perf-cycle-ack-due">Acknowledge due</Label>
          <Input id="perf-cycle-ack-due" type="date" value={form.acknowledgeDueDate} onChange={(e) => setForm((f) => ({ ...f, acknowledgeDueDate: e.target.value }))} />
        </div>
      </div>

      <section className="space-y-2 rounded-lg border p-3">
        <p className="text-sm font-semibold">Participants</p>
        <div className="grid gap-2 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
          <div className="space-y-1">
            <Label id="perf-cycle-employee-label" className="text-xs">Employee</Label>
            <Select value={draft.employeeId || "none"} onValueChange={(v) => setDraft((d) => ({ ...d, employeeId: v === "none" ? "" : v }))}>
              <SelectTrigger aria-labelledby="perf-cycle-employee-label"><SelectValue placeholder="Select employee" /></SelectTrigger>
              <SelectContent>
                <SelectItem value="none">Select employee</SelectItem>
                {employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.name} · {e.employeeCode}</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label id="perf-cycle-reviewer-label" className="text-xs">Reviewer (optional)</Label>
            <Select value={draft.reviewerId || "none"} onValueChange={(v) => setDraft((d) => ({ ...d, reviewerId: v === "none" ? "" : v }))}>
              <SelectTrigger aria-labelledby="perf-cycle-reviewer-label"><SelectValue placeholder="Assign later" /></SelectTrigger>
              <SelectContent>
                <SelectItem value="none">Assign later</SelectItem>
                {employees.filter((e) => e.id !== draft.employeeId).map((e) => <SelectItem key={e.id} value={e.id}>{e.name} · {e.employeeCode}</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
          <Button type="button" variant="outline" disabled={!draft.employeeId || participants.some((p) => p.employeeId === draft.employeeId)}
            onClick={() => { setParticipants((rows) => [...rows, draft]); setDraft({ employeeId: "", reviewerId: "" }); }}>
            <UserPlus className="mr-1.5 h-4 w-4" /> Add
          </Button>
        </div>
        {participants.length === 0 ? (
          <p className="text-xs text-muted-foreground">Add at least one participant.</p>
        ) : (
          <ul className="space-y-1.5">
            {participants.map((participant) => {
              const employee = employees.find((e) => e.id === participant.employeeId);
              const reviewer = employees.find((e) => e.id === participant.reviewerId);
              return (
                <li key={participant.employeeId} className="flex items-center justify-between gap-2 rounded-md bg-muted/40 px-2.5 py-1.5 text-sm">
                  <span className="min-w-0 truncate">
                    {employee ? `${employee.name} · ${employee.employeeCode}` : participant.employeeId}
                    {reviewer ? <span className="text-muted-foreground"> · reviewer {reviewer.name}</span> : null}
                  </span>
                  <span className="flex items-center gap-1.5">
                    <Badge variant="outline" className="text-2xs">{reviewer ? "Reviewer set" : "No reviewer"}</Badge>
                    <Button type="button" variant="ghost" size="icon" aria-label={`Remove ${employee?.name ?? participant.employeeId}`}
                      onClick={() => setParticipants((rows) => rows.filter((p) => p.employeeId !== participant.employeeId))}>
                      <Trash2 className="h-4 w-4" />
                    </Button>
                  </span>
                </li>
              );
            })}
          </ul>
        )}
        {employeesQ.isError ? (
          <InlineErrorMessage message={employeesQ.error.message} error={employeesQ.error} onRetry={() => void employeesQ.refetch()} />
        ) : null}
      </section>

      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!valid}>Launch cycle</FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}
