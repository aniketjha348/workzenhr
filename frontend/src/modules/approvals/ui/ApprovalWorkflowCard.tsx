"use client";

// WorkZen HR — approval workflow card (split from `approvals-bits.tsx`,
// plan §6): one configured workflow, its level summary, active toggle and
// delete confirmation. Level/row DTOs live in `../types`.
import { useState } from "react";
import { GitBranch, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import type { WorkflowLevel, WorkflowRow } from "../types";

export function levelSummary(level: WorkflowLevel): string {
  if (level.approverType === "MANAGER") return `Reporting manager${(level.managerDepth ?? 1) > 1 ? ` (level ${level.managerDepth})` : ""}`;
  if (level.approverType === "ROLE") return `Role: ${level.approverRole ?? "?"}`;
  return `User: ${level.approverUserId ? level.approverUserId.slice(-6) : "?"}`;
}

// ---------- Workflow card ----------

export function WorkflowCard({ workflow, onEdit, onChanged }: {
  workflow: WorkflowRow;
  onEdit: () => void;
  onChanged: () => void;
}) {
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState(false);
  async function toggle() {
    setBusy(true);
    try {
      await api.patch(`/api/v1/tenant/approvals/workflows/${workflow.id}`, { isActive: !workflow.isActive });
      onChanged();
    } catch (e) {
      toast.error((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  async function remove() {
    setBusy(true);
    try {
      await api.del(`/api/v1/tenant/approvals/workflows/${workflow.id}`);
      setConfirming(false);
      onChanged();
    } catch (e) {
      toast.error((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className="rounded-lg border bg-card p-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <div className="flex items-center gap-2">
            <GitBranch className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            <span className="font-medium">{workflow.name}</span>
            <Badge variant="secondary">{workflow.moduleLabel}</Badge>
            {!workflow.isActive && <Badge variant="outline">Inactive</Badge>}
          </div>
          {workflow.description && <p className="mt-1 text-sm text-muted-foreground">{workflow.description}</p>}
        </div>
        <div className="flex items-center gap-2">
          <Switch checked={workflow.isActive} onCheckedChange={toggle} disabled={busy} aria-label={`Toggle ${workflow.name}`} />
          <Button variant="outline" size="sm" onClick={onEdit} disabled={busy}>Edit</Button>
          <Button variant="ghost" size="sm" onClick={() => setConfirming(true)} disabled={busy} aria-label={`Delete ${workflow.name}`}>
            <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
          </Button>
        </div>
      </div>
      <ol className="mt-3 space-y-1.5">
        {workflow.levels.map((level, i) => (
          <li key={i} className="flex items-center gap-2 text-sm text-muted-foreground">
            <span className="flex h-5 w-5 items-center justify-center rounded-full bg-muted text-xs font-medium">{i + 1}</span>
            {levelSummary(level)}
          </li>
        ))}
      </ol>
      <ConfirmDialog
        open={confirming}
        onOpenChange={setConfirming}
        title="Delete this workflow?"
        description="Requests already in flight keep their materialised chain; new requests will use the remaining active workflow, if any."
        confirmLabel="Delete"
        destructive
        onConfirm={remove}
      />
    </div>
  );
}
