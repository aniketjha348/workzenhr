"use client";

// WorkZen HR — Onboarding & Exit: exit-flow config form dialog (V14).
// Clearance steps are edited as repeatable rows (title / category /
// offsetDays vs last working day / mandatory) and serialized to the JSON
// array string the backend stores verbatim. Unknown step keys present in
// an existing flow (description, assigneeEmail, remindBeforeDays…) are
// preserved untouched on save; a flow whose stored JSON cannot be parsed
// falls back to a raw-JSON editor.

import { useState } from "react";
import { Plus, Trash2 } from "lucide-react";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { TASK_CATEGORY_OPTIONS } from "./CategoryChip";
import {
  EXIT_FLOW_TYPE_OPTIONS,
  parseClearanceSteps,
  serializeClearanceSteps,
  type ClearanceStepRow,
  type ExitFlowConfigDto,
} from "./lifecycle-v14-types";

export interface ExitFlowForm {
  exitType: string;
  name: string;
  isActive: boolean;
  /** Serialized JSON array string (backend stores it verbatim). */
  clearanceStepsJson: string;
}

interface FormState {
  exitType: string;
  name: string;
  isActive: boolean;
  steps: ClearanceStepRow[];
  /** When the stored steps cannot be parsed, edit the raw JSON instead. */
  rawMode: boolean;
  rawJson: string;
}

const EMPTY_STEP: ClearanceStepRow = { title: "", category: "HR", offsetDays: "0", mandatory: true, raw: {} };

function seedFrom(flow: ExitFlowConfigDto | null): FormState {
  if (!flow) {
    return { exitType: "RESIGNATION", name: "", isActive: true, steps: [{ ...EMPTY_STEP }], rawMode: false, rawJson: "" };
  }
  const { steps, rawOk } = parseClearanceSteps(flow.clearanceSteps);
  return {
    exitType: flow.exitType,
    name: flow.name,
    isActive: flow.isActive,
    steps: steps.length > 0 ? steps : [{ ...EMPTY_STEP }],
    rawMode: !rawOk,
    rawJson: flow.clearanceSteps,
  };
}

export function ExitFlowFormDialog({
  flow,
  open,
  onOpenChange,
  loading,
  onSubmit,
}: {
  flow: ExitFlowConfigDto | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSubmit: (form: ExitFlowForm) => void;
}) {
  const [form, setForm] = useState<FormState>(seedFrom(null));

  const seedKey = open ? (flow?.id ?? "new") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm(seedFrom(flow));
  }

  const updateStep = (index: number, patch: Partial<ClearanceStepRow>) =>
    setForm((f) => ({ ...f, steps: f.steps.map((s, i) => (i === index ? { ...s, ...patch } : s)) }));
  const addStep = () => setForm((f) => ({ ...f, steps: [...f.steps, { ...EMPTY_STEP }] }));
  const removeStep = (index: number) =>
    setForm((f) => ({ ...f, steps: f.steps.filter((_, i) => i !== index) }));

  const json = form.rawMode ? form.rawJson.trim() : serializeClearanceSteps(form.steps);
  const jsonOk = json.startsWith("[") && json.endsWith("]");
  const hasStep = form.rawMode ? jsonOk && json.length > 2 : form.steps.some((s) => s.title.trim() !== "");
  const valid = form.name.trim().length > 0 && jsonOk && hasStep;

  function submit() {
    onSubmit({ exitType: form.exitType, name: form.name.trim(), isActive: form.isActive, clearanceStepsJson: json });
  }

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{flow ? `Edit ${flow.name}` : "New exit flow"}</DialogTitle>
          <DialogDescription>
            Per-exit-type clearance checklist seeded when an exit is initiated. Only one flow per type can be active —
            activating replaces the incumbent.
          </DialogDescription>
        </DialogHeader>
        <div className="max-h-[68vh] space-y-4 overflow-y-auto pr-1">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="flow-type">Exit type</Label>
              <Select value={form.exitType} onValueChange={(v) => setForm({ ...form, exitType: v })}>
                <SelectTrigger id="flow-type" className="w-full">
                  <SelectValue placeholder="Pick an exit type" />
                </SelectTrigger>
                <SelectContent>
                  {EXIT_FLOW_TYPE_OPTIONS.map((o) => (
                    <SelectItem key={o.value} value={o.value}>
                      {o.label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="flow-name">Name</Label>
              <Input
                id="flow-name"
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="e.g. Standard resignation clearance"
              />
            </div>
          </div>

          <div className="space-y-1.5">
            <label className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
              <span className="text-sm font-medium">Active</span>
              <Switch checked={form.isActive} onCheckedChange={(v) => setForm({ ...form, isActive: v })} aria-label="Active" />
            </label>
            <p className="text-xs text-muted-foreground">
              The active flow for this exit type seeds new exits; other flows of the type stay available for reference.
            </p>
          </div>

          {form.rawMode ? (
            <div className="space-y-1.5">
              <Label htmlFor="flow-raw">Clearance steps (JSON array)</Label>
              <Textarea
                id="flow-raw"
                rows={8}
                className="font-mono text-xs"
                value={form.rawJson}
                onChange={(e) => setForm({ ...form, rawJson: e.target.value })}
              />
              <p className="text-xs text-muted-foreground">
                This flow&apos;s stored steps could not be parsed into rows, so the raw JSON is edited directly. It must
                remain a JSON array string.
              </p>
            </div>
          ) : (
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <Label>Clearance steps</Label>
                <Button variant="outline" size="sm" onClick={addStep}>
                  <Plus className="mr-1 h-3.5 w-3.5" /> Add step
                </Button>
              </div>
              <p className="text-xs text-muted-foreground">
                Offset days are relative to the last working day (negative = before LWD).
              </p>
              {form.steps.map((step, i) => (
                <div key={i} className="grid grid-cols-1 items-end gap-2 rounded-md border px-3 py-2.5 sm:grid-cols-[1fr_130px_100px_90px_auto]">
                  <div className="space-y-1">
                    <Label htmlFor={`step-title-${i}`} className="text-xs">Title</Label>
                    <Input
                      id={`step-title-${i}`}
                      value={step.title}
                      onChange={(e) => updateStep(i, { title: e.target.value })}
                      placeholder="e.g. IT clearance"
                    />
                  </div>
                  <div className="space-y-1">
                    <Label htmlFor={`step-cat-${i}`} className="text-xs">Category</Label>
                    <Select value={step.category} onValueChange={(v) => updateStep(i, { category: v })}>
                      <SelectTrigger id={`step-cat-${i}`} className="w-full">
                        <SelectValue placeholder="Category" />
                      </SelectTrigger>
                      <SelectContent>
                        {TASK_CATEGORY_OPTIONS.map((c) => (
                          <SelectItem key={c.value} value={c.value}>
                            {c.label}
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>
                  <div className="space-y-1">
                    <Label htmlFor={`step-offset-${i}`} className="text-xs">Offset (days)</Label>
                    <Input
                      id={`step-offset-${i}`}
                      type="number"
                      step={1}
                      className="tabular-nums"
                      value={step.offsetDays}
                      onChange={(e) => updateStep(i, { offsetDays: e.target.value })}
                    />
                  </div>
                  <div className="flex items-center gap-2 pb-2">
                    <Switch
                      checked={step.mandatory}
                      onCheckedChange={(v) => updateStep(i, { mandatory: v })}
                      aria-label={`Mandatory step ${i + 1}`}
                    />
                    <span className="text-xs text-muted-foreground">Mandatory</span>
                  </div>
                  <Button
                    variant="ghost"
                    size="icon"
                    className="mb-1 h-8 w-8 text-muted-foreground hover:text-danger dark:hover:text-danger"
                    aria-label={`Remove step ${i + 1}`}
                    onClick={() => removeStep(i)}
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </Button>
                </div>
              ))}
            </div>
          )}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={submit}>
            {flow ? "Save changes" : "Create flow"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
