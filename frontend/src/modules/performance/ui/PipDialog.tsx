"use client";

// Performance (issue #113) — PIP editor: create an improvement plan or
// update objectives, check-ins and the HR-only outcome state.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { PipCheckinDTO, PipDTO, PipObjectiveDTO } from "@/modules/performance/types";
import { FormDialog } from "@/components/shared/FormDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { PIP_CHECKIN_STATUSES, PIP_OBJECTIVE_STATUSES, PIP_OUTCOMES } from "./performance-constants";

const EMPTY_OBJECTIVE: PipObjectiveDTO = { title: "", target: "", status: "OPEN" };
const EMPTY_CHECKIN: PipCheckinDTO = { date: "", note: "", status: "PENDING" };

export function PipDialog({ open, onOpenChange, pip, readOnly = false }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  pip: PipDTO | null;
  readOnly?: boolean;
}) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canManage = hasPerm(permissions, "performance:manage_cycles");
  const employeesQ = useEmployeeOptions({ status: "ACTIVE", enabled: open && !pip });

  const initialForm = pip
    ? { title: pip.title, reason: pip.reason ?? "", startDate: pip.startDate, endDate: pip.endDate }
    : { title: "", reason: "", startDate: "", endDate: "" };
  const [employeeId, setEmployeeId] = useState(pip?.employeeId ?? "");
  const [form, setForm] = useState(initialForm);
  const [objectives, setObjectives] = useState<PipObjectiveDTO[]>(pip?.objectives.length ? pip.objectives : [{ ...EMPTY_OBJECTIVE }]);
  const [checkins, setCheckins] = useState<PipCheckinDTO[]>(pip?.checkins ?? []);
  const [outcome, setOutcome] = useState(pip?.outcome ?? "ACTIVE");
  const [outcomeNote, setOutcomeNote] = useState(pip?.outcomeNote ?? "");
  const [baseline] = useState(() => JSON.stringify({
    employeeId: pip?.employeeId ?? "", form: initialForm,
    objectives: pip?.objectives ?? [], checkins: pip?.checkins ?? [],
    outcome: pip?.outcome ?? "ACTIVE", outcomeNote: pip?.outcomeNote ?? "",
  }));
  const dirty = JSON.stringify({ employeeId, form, objectives, checkins, outcome, outcomeNote }) !== baseline;

  const mutation = useMutation({
    mutationFn: () => pip
      ? api.patch(`/api/v1/tenant/performance/pips/${pip.id}`, {
        objectives: objectives.filter((o) => o.title.trim()),
        checkins: checkins.filter((c) => c.date),
        endDate: form.endDate,
        ...(canManage ? { outcome, ...(outcomeNote.trim() ? { outcomeNote: outcomeNote.trim() } : {}) } : {}),
      })
      : api.post("/api/v1/tenant/performance/pips", {
        employeeId,
        title: form.title.trim(),
        ...(form.reason.trim() ? { reason: form.reason.trim() } : {}),
        objectives: objectives.filter((o) => o.title.trim()),
        startDate: form.startDate,
        endDate: form.endDate,
        checkins: checkins.filter((c) => c.date),
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-pips"] });
      toast.success(pip ? "PIP updated." : "PIP created.");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const objectivesValid = objectives.filter((o) => o.title.trim()).length > 0;
  const valid = pip
    ? objectivesValid && form.endDate !== ""
    : employeeId !== "" && form.title.trim().length >= 3 && form.startDate !== "" && form.endDate !== ""
      && form.endDate >= form.startDate && objectivesValid;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={pip ? `Update PIP · ${pip.title}` : "New performance improvement plan"}
      description={pip ? `${pip.employeeName ?? pip.employeeId} · ${pip.startDate} – ${pip.endDate}` : "Objectives, check-in schedule and outcome state."}
      maxWidth="xl"
      dirty={!readOnly && dirty}
      submitting={mutation.isPending}
      onSubmit={readOnly ? undefined : () => { if (valid) mutation.mutate(); }}
      footer={readOnly ? (
        <FormDialog.Footer>
          <FormDialog.Cancel>Close</FormDialog.Cancel>
        </FormDialog.Footer>
      ) : null}
    >
      <fieldset disabled={readOnly} className="m-0 min-w-0 space-y-4 border-0 p-0">
      <div className="grid gap-3 sm:grid-cols-2">
        {!pip && (
          <div className="space-y-1.5 sm:col-span-2">
            <Label id="pip-employee-label">Employee</Label>
            <Select value={employeeId || "none"} onValueChange={(v) => setEmployeeId(v === "none" ? "" : v)}>
              <SelectTrigger aria-labelledby="pip-employee-label"><SelectValue placeholder="Select employee" /></SelectTrigger>
              <SelectContent>
                <SelectItem value="none">Select employee</SelectItem>
                {(employeesQ.data ?? []).map((e) => <SelectItem key={e.id} value={e.id}>{e.name} · {e.employeeCode}</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
        )}
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="pip-title">Title</Label>
          <Input id="pip-title" value={form.title} disabled={!!pip} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} placeholder="e.g. Delivery consistency plan" />
        </div>
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="pip-reason">Reason (optional)</Label>
          <Textarea id="pip-reason" rows={2} value={form.reason} disabled={!!pip} onChange={(e) => setForm((f) => ({ ...f, reason: e.target.value }))} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="pip-start">Start date</Label>
          <Input id="pip-start" type="date" value={form.startDate} disabled={!!pip} onChange={(e) => setForm((f) => ({ ...f, startDate: e.target.value }))} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="pip-end">End date</Label>
          <Input id="pip-end" type="date" value={form.endDate} aria-invalid={(!!form.startDate && form.endDate < form.startDate) || undefined}
            aria-describedby="pip-end-hint" onChange={(e) => setForm((f) => ({ ...f, endDate: e.target.value }))} />
          <p id="pip-end-hint" className="text-xs text-muted-foreground">End date must be on or after the start date.</p>
        </div>
      </div>

      <section className="space-y-2">
        <div className="flex items-center justify-between">
          <p className="text-sm font-semibold">Objectives</p>
          <Button type="button" variant="outline" size="sm" onClick={() => setObjectives((rows) => [...rows, { ...EMPTY_OBJECTIVE }])}>
            <Plus className="mr-1.5 h-3.5 w-3.5" /> Add objective
          </Button>
        </div>
        <ul className="space-y-2">
          {objectives.map((objective, index) => (
            <li key={index} className="grid items-end gap-2 rounded-md border p-2.5 sm:grid-cols-[1fr_1fr_130px_auto]">
              <div className="space-y-1">
                <Label htmlFor={`pip-objective-${index}`} className="text-xs">Objective</Label>
                <Input id={`pip-objective-${index}`} value={objective.title}
                  onChange={(e) => setObjectives((rows) => rows.map((row, i) => i === index ? { ...row, title: e.target.value } : row))} />
              </div>
              <div className="space-y-1">
                <Label htmlFor={`pip-target-${index}`} className="text-xs">Success measure</Label>
                <Input id={`pip-target-${index}`} value={objective.target ?? ""}
                  onChange={(e) => setObjectives((rows) => rows.map((row, i) => i === index ? { ...row, target: e.target.value } : row))} />
              </div>
              <div className="space-y-1">
                <Label id={`pip-objective-status-${index}`} className="text-xs">Status</Label>
                <Select value={objective.status} onValueChange={(v) => setObjectives((rows) => rows.map((row, i) => i === index ? { ...row, status: v } : row))}>
                  <SelectTrigger aria-labelledby={`pip-objective-status-${index}`}><SelectValue /></SelectTrigger>
                  <SelectContent>
                    {PIP_OBJECTIVE_STATUSES.map((s) => <SelectItem key={s} value={s}>{s.replace("_", " ")}</SelectItem>)}
                  </SelectContent>
                </Select>
              </div>
              <Button type="button" variant="ghost" size="icon" aria-label={`Remove objective ${index + 1}`}
                disabled={objectives.length === 1}
                onClick={() => setObjectives((rows) => rows.filter((_, i) => i !== index))}>
                <Trash2 className="h-4 w-4" />
              </Button>
            </li>
          ))}
        </ul>
      </section>

      <section className="space-y-2">
        <div className="flex items-center justify-between">
          <p className="text-sm font-semibold">Check-ins</p>
          <Button type="button" variant="outline" size="sm" onClick={() => setCheckins((rows) => [...rows, { ...EMPTY_CHECKIN }])}>
            <Plus className="mr-1.5 h-3.5 w-3.5" /> Add check-in
          </Button>
        </div>
        {checkins.length === 0 ? (
          <p className="text-xs text-muted-foreground">No check-ins scheduled.</p>
        ) : (
          <ul className="space-y-2">
            {checkins.map((checkin, index) => (
              <li key={index} className="grid items-end gap-2 rounded-md border p-2.5 sm:grid-cols-[140px_1fr_130px_auto]">
                <div className="space-y-1">
                  <Label htmlFor={`pip-checkin-date-${index}`} className="text-xs">Date</Label>
                  <Input id={`pip-checkin-date-${index}`} type="date" value={checkin.date}
                    onChange={(e) => setCheckins((rows) => rows.map((row, i) => i === index ? { ...row, date: e.target.value } : row))} />
                </div>
                <div className="space-y-1">
                  <Label htmlFor={`pip-checkin-note-${index}`} className="text-xs">Note</Label>
                  <Input id={`pip-checkin-note-${index}`} value={checkin.note ?? ""}
                    onChange={(e) => setCheckins((rows) => rows.map((row, i) => i === index ? { ...row, note: e.target.value } : row))} />
                </div>
                <div className="space-y-1">
                  <Label id={`pip-checkin-status-${index}`} className="text-xs">Status</Label>
                  <Select value={checkin.status} onValueChange={(v) => setCheckins((rows) => rows.map((row, i) => i === index ? { ...row, status: v } : row))}>
                    <SelectTrigger aria-labelledby={`pip-checkin-status-${index}`}><SelectValue /></SelectTrigger>
                    <SelectContent>
                      {PIP_CHECKIN_STATUSES.map((s) => <SelectItem key={s} value={s}>{s}</SelectItem>)}
                    </SelectContent>
                  </Select>
                </div>
                <Button type="button" variant="ghost" size="icon" aria-label={`Remove check-in ${index + 1}`}
                  onClick={() => setCheckins((rows) => rows.filter((_, i) => i !== index))}>
                  <Trash2 className="h-4 w-4" />
                </Button>
              </li>
            ))}
          </ul>
        )}
      </section>

      {pip && canManage && (
        <section className="space-y-2 rounded-lg border p-3">
          <p className="text-sm font-semibold">Outcome (HR only)</p>
          <div className="grid gap-2 sm:grid-cols-[160px_1fr]">
            <Select value={outcome} onValueChange={setOutcome}>
              <SelectTrigger aria-label="PIP outcome"><SelectValue /></SelectTrigger>
              <SelectContent>
                {PIP_OUTCOMES.map((o) => <SelectItem key={o} value={o}>{o}</SelectItem>)}
              </SelectContent>
            </Select>
            <Input aria-label="Outcome note" value={outcomeNote} onChange={(e) => setOutcomeNote(e.target.value)} placeholder="Outcome note (optional)" />
          </div>
          <Badge variant="outline" className="text-2xs">Current: {pip.outcome}</Badge>
        </section>
      )}
      </fieldset>

      {!readOnly && (
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>{pip ? "Save PIP" : "Create PIP"}</FormDialog.Submit>
        </FormDialog.Footer>
      )}
    </FormDialog>
  );
}
