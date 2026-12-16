"use client";

// WorkZen HR — approval workflow editor dialog (split from
// `approvals-bits.tsx`, plan §6; the card half lives in
// `./ApprovalWorkflowCard`, and level/row DTOs in `../types`).
import { useState } from "react";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import type { ApproverOptions, WorkflowLevel, WorkflowRow } from "../types";

// ---------- Workflow editor ----------

const EMPTY_LEVEL: WorkflowLevel = { approverType: "MANAGER", managerDepth: 1 };

export function WorkflowDialog({
  open, onOpenChange, workflow, modules, options, optionsLoading, optionsError, onRetryOptions, onSaved,
}: {
  open: boolean;
  onOpenChange: (v: boolean) => void;
  workflow: WorkflowRow | null;
  modules: { value: string; label: string }[];
  options: ApproverOptions | undefined;
  optionsLoading: boolean;
  optionsError: string | null;
  onRetryOptions: () => void;
  onSaved: () => void;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        {open && (
          <WorkflowForm
            key={workflow?.id ?? "new"}
            workflow={workflow}
            modules={modules}
            options={options}
            optionsLoading={optionsLoading}
            optionsError={optionsError}
            onRetryOptions={onRetryOptions}
            onSaved={onSaved}
            onClose={() => onOpenChange(false)}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

function WorkflowForm({
  workflow, modules, options, optionsLoading, optionsError, onRetryOptions, onSaved, onClose,
}: {
  workflow: WorkflowRow | null;
  modules: { value: string; label: string }[];
  options: ApproverOptions | undefined;
  optionsLoading: boolean;
  optionsError: string | null;
  onRetryOptions: () => void;
  onSaved: () => void;
  onClose: () => void;
}) {
  const [name, setName] = useState(workflow?.name ?? "");
  const [module, setModule] = useState(workflow?.module ?? "LEAVE");
  const [description, setDescription] = useState(workflow?.description ?? "");
  const [active, setActive] = useState(workflow?.isActive ?? true);
  const [levels, setLevels] = useState<WorkflowLevel[]>(
    workflow?.levels.length ? workflow.levels : [EMPTY_LEVEL]
  );
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function patchLevel(index: number, patch: Partial<WorkflowLevel>) {
    setLevels((rows) => rows.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }

  async function save() {
    setSaving(true);
    setError(null);
    try {
      const body = { module, name, description: description || null, levels, isActive: active };
      if (workflow) await api.patch(`/api/v1/tenant/approvals/workflows/${workflow.id}`, body);
      else await api.post("/api/v1/tenant/approvals/workflows", body);
      onSaved();
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Could not save the workflow.");
    } finally {
      setSaving(false);
    }
  }

  const hasRoleOrUserLevels = levels.some((l) => l.approverType === "ROLE" || l.approverType === "USER");
  const allLevelsComplete = levels.every((l) => {
    if (l.approverType === "MANAGER") return (l.managerDepth ?? 1) >= 1 && (l.managerDepth ?? 1) <= 5;
    if (l.approverType === "ROLE") return Boolean(l.approverRole);
    return Boolean(l.approverUserId);
  });
  const valid = name.trim().length >= 2 && levels.length > 0 && allLevelsComplete && (!hasRoleOrUserLevels || (options && !optionsError));

  return (
    <form
      className="space-y-4"
      onSubmit={(e) => {
        e.preventDefault();
        if (valid && !saving) void save();
      }}
    >
        <DialogHeader>
          <DialogTitle>{workflow ? "Edit approval workflow" : "New approval workflow"}</DialogTitle>
          <DialogDescription>
            Requests route through each level in order (up to 5 levels).
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="wf-name">Workflow name <span aria-hidden="true" className="text-destructive">*</span></Label>
              <Input id="wf-name" required aria-required="true" value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Leave approvals…" />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="wf-module">Applies to</Label>
              <Select value={module} onValueChange={setModule} disabled={Boolean(workflow)}>
                <SelectTrigger id="wf-module"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {modules.map((m) => <SelectItem key={m.value} value={m.value}>{m.label}</SelectItem>)}
                </SelectContent>
              </Select>
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="wf-desc">Description (optional)</Label>
            <Textarea id="wf-desc" value={description} onChange={(e) => setDescription(e.target.value)} rows={2} />
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <Label>Approval levels</Label>
              <Button type="button" variant="outline" size="sm" disabled={levels.length >= 5}
                onClick={() => setLevels((rows) => [...rows, { ...EMPTY_LEVEL }])}>
                <Plus className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Add level
              </Button>
            </div>
            {levels.map((level, i) => (
              <div key={i} className="space-y-2 rounded-lg border p-3">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Level {i + 1}</span>
                  <Button type="button" variant="ghost" size="sm" disabled={levels.length === 1}
                    onClick={() => setLevels((rows) => rows.filter((_, j) => j !== i))}
                    aria-label={`Remove level ${i + 1}`}>
                    <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                  </Button>
                </div>
                <div className="grid gap-2 sm:grid-cols-3">
                  <Select value={level.approverType} onValueChange={(v) => patchLevel(i, { approverType: v as WorkflowLevel["approverType"] })}>
                    <SelectTrigger aria-label={`Level ${i + 1} approver type`}><SelectValue /></SelectTrigger>
                    <SelectContent>
                      <SelectItem value="MANAGER">Reporting manager</SelectItem>
                      <SelectItem value="ROLE">By role</SelectItem>
                      <SelectItem value="USER">Specific user</SelectItem>
                    </SelectContent>
                  </Select>
                  {level.approverType === "MANAGER" && (
                    <Input type="number" min={1} max={5} value={level.managerDepth ?? 1}
                      aria-label={`Level ${i + 1} manager depth`}
                      onChange={(e) => patchLevel(i, { managerDepth: Number(e.target.value) || 1 })} />
                  )}
                  {level.approverType === "ROLE" && (
                    <div className="space-y-1.5">
                      {optionsLoading ? (
                        <Input placeholder="Loading approvers…" disabled />
                      ) : optionsError ? (
                        <div className="space-y-1.5">
                          <p className="text-sm text-destructive" role="alert">
                            Could not load roles — <button type="button" className="underline" onClick={onRetryOptions}>try again</button>
                          </p>
                          <Select value={level.approverRole ?? ""} onValueChange={(v) => patchLevel(i, { approverRole: v })} disabled>
                            <SelectTrigger aria-label={`Level ${i + 1} approver role`}><SelectValue placeholder="Choose a role" /></SelectTrigger>
                            <SelectContent>
                              {(options?.roles ?? []).map((r) => <SelectItem key={r.value} value={r.value}>{r.label}</SelectItem>)}
                            </SelectContent>
                          </Select>
                        </div>
                      ) : (
                        <Select value={level.approverRole ?? ""} onValueChange={(v) => patchLevel(i, { approverRole: v })}>
                          <SelectTrigger aria-label={`Level ${i + 1} approver role`}><SelectValue placeholder="Choose a role" /></SelectTrigger>
                          <SelectContent>
                            {(options?.roles ?? []).map((r) => <SelectItem key={r.value} value={r.value}>{r.label}</SelectItem>)}
                          </SelectContent>
                        </Select>
                      )}
                    </div>
                  )}
                  {level.approverType === "USER" && (
                    <div className="space-y-1.5">
                      {optionsLoading ? (
                        <Input placeholder="Loading approvers…" disabled />
                      ) : optionsError ? (
                        <div className="space-y-1.5">
                          <p className="text-sm text-destructive" role="alert">
                            Could not load members — <button type="button" className="underline" onClick={onRetryOptions}>try again</button>
                          </p>
                          <Select value={level.approverUserId ?? ""} onValueChange={(v) => patchLevel(i, { approverUserId: v })} disabled>
                            <SelectTrigger aria-label={`Level ${i + 1} approver user`}><SelectValue placeholder="Choose a member" /></SelectTrigger>
                            <SelectContent>
                              {(options?.users ?? []).map((u) => <SelectItem key={u.id} value={u.id}>{u.email}</SelectItem>)}
                            </SelectContent>
                          </Select>
                        </div>
                      ) : (
                        <Select value={level.approverUserId ?? ""} onValueChange={(v) => patchLevel(i, { approverUserId: v })}>
                          <SelectTrigger aria-label={`Level ${i + 1} approver user`}><SelectValue placeholder="Choose a member" /></SelectTrigger>
                          <SelectContent>
                            {(options?.users ?? []).map((u) => <SelectItem key={u.id} value={u.id}>{u.email}</SelectItem>)}
                          </SelectContent>
                        </Select>
                      )}
                    </div>
                  )}
                  <Input value={level.label ?? ""} placeholder="Label (optional)"
                    aria-label={`Level ${i + 1} label`}
                    onChange={(e) => patchLevel(i, { label: e.target.value })} />
                </div>
              </div>
            ))}
          </div>

          <div className="flex items-center gap-2">
            <Switch id="wf-active" checked={active} onCheckedChange={setActive} />
            <Label htmlFor="wf-active">Active</Label>
          </div>
          {error && <p className="text-sm text-destructive" role="alert">{error}</p>}
        </div>

        <DialogFooter>
          <Button type="button" variant="outline" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={!valid || saving} aria-busy={saving || undefined}>{saving ? "Saving…" : "Save workflow"}</Button>
        </DialogFooter>
      </form>
    );
}
