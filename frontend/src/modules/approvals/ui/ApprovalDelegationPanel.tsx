"use client";

// WorkZen HR — out-of-office delegation panel (issue #111).
//
// A manager hands their approval decisions to a colleague for a bounded
// window without touching the chain's approver assignment: the Inbox shows the
// delegated rows to both sides and the backend authorises the delegate while
// the window is active. Configuration lives here (Approvals → Delegation) so
// the Inbox stays a decision surface.

import { useState } from "react";
import { CalendarClock, Plus, UserCheck } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Skeleton } from "@/components/ui/skeleton";
import { fmtDateTime } from "@/shared/utils/format";
import {
  useApprovalDelegationOptions,
  useApprovalDelegations,
  useCreateApprovalDelegation,
  useRevokeApprovalDelegation,
} from "../services/approval-queries";
import type { ApprovalDelegationRow } from "../types";

const ALL_MODULES = "ALL";

function today(): string {
  return new Date().toISOString().slice(0, 10);
}

function plusDays(days: number): string {
  const date = new Date();
  date.setDate(date.getDate() + days);
  return date.toISOString().slice(0, 10);
}

function stateOf(row: ApprovalDelegationRow): { label: string; tone: string } {
  if (row.revokedAt) return { label: "Revoked", tone: "text-muted-foreground" };
  if (row.active) return { label: "Active", tone: "border-success/30 bg-success-subtle text-success" };
  if (new Date(row.startsAt).getTime() > Date.now()) {
    return { label: "Upcoming", tone: "border-warning/40 bg-warning-subtle text-warning-foreground dark:text-warning" };
  }
  return { label: "Ended", tone: "text-muted-foreground" };
}

function DelegationList({
  rows, direction, onRevoke, revoking,
}: {
  rows: ApprovalDelegationRow[];
  direction: "outgoing" | "incoming";
  onRevoke?: (id: string) => void;
  revoking: boolean;
}) {
  if (rows.length === 0) {
    return (
      <p className="rounded-lg border border-dashed px-3 py-6 text-center text-sm text-muted-foreground">
        {direction === "outgoing"
          ? "You have not handed your approvals to anyone."
          : "Nobody has handed their approvals to you."}
      </p>
    );
  }
  return (
    <ul className="space-y-2">
      {rows.map((row) => {
        const state = stateOf(row);
        return (
          <li key={row.id} className="flex flex-wrap items-start justify-between gap-3 rounded-lg border bg-card p-3">
            <div className="min-w-0">
              <p className="flex flex-wrap items-center gap-2 text-sm font-medium">
                <UserCheck className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
                {direction === "outgoing" ? row.delegateEmail ?? row.delegateUserId : row.delegatorEmail ?? row.delegatorUserId}
                <Badge variant="outline" className={state.tone}>{state.label}</Badge>
                <Badge variant="outline">{row.moduleLabel}</Badge>
              </p>
              <p className="mt-1 text-xs text-muted-foreground">
                <CalendarClock className="mr-1 inline h-3 w-3" aria-hidden="true" />
                {fmtDateTime(row.startsAt)} – {fmtDateTime(row.endsAt)}
                {row.note ? ` · ${row.note}` : ""}
              </p>
            </div>
            {direction === "outgoing" && !row.revokedAt && onRevoke && (
              <Button variant="outline" size="sm" disabled={revoking} onClick={() => onRevoke(row.id)}>
                Revoke
              </Button>
            )}
          </li>
        );
      })}
    </ul>
  );
}

export function ApprovalDelegationPanel() {
  const [dialogOpen, setDialogOpen] = useState(false);
  const [revokingId, setRevokingId] = useState<string | null>(null);
  const delegationsQ = useApprovalDelegations();
  const revoke = useRevokeApprovalDelegation();

  const outgoing = delegationsQ.data?.outgoing ?? [];
  const incoming = delegationsQ.data?.incoming ?? [];

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-sm font-semibold">Out-of-office delegation</h2>
          <p className="mt-1 text-xs text-muted-foreground">
            Hand your approval decisions to a colleague for a date range. Both sides see a banner in
            the Inbox, and the audit trail still names the original approver.
          </p>
        </div>
        <Button size="sm" onClick={() => setDialogOpen(true)}>
          <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> Delegate approvals
        </Button>
      </div>

      {delegationsQ.isLoading ? (
        <div className="space-y-4" role="status" aria-label="Loading delegations">
          <div className="space-y-2">
            <Skeleton className="h-3.5 w-32" />
            <Skeleton className="h-16 w-full rounded-lg" />
          </div>
          <div className="space-y-2">
            <Skeleton className="h-3.5 w-28" />
            <Skeleton className="h-16 w-full rounded-lg" />
          </div>
        </div>
      ) : delegationsQ.isError ? (
        <InlineErrorMessage
          message={delegationsQ.error instanceof Error ? delegationsQ.error.message : "Could not load delegations."}
          error={delegationsQ.error}
          onRetry={() => void delegationsQ.refetch()}
        />
      ) : (
        <>
          <section aria-labelledby="delegation-outgoing" className="space-y-2">
            <h3 id="delegation-outgoing" className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
              Covering for me
            </h3>
            <DelegationList
              rows={outgoing}
              direction="outgoing"
              revoking={revoke.isPending}
              onRevoke={(id) => setRevokingId(id)}
            />
          </section>
          <section aria-labelledby="delegation-incoming" className="space-y-2">
            <h3 id="delegation-incoming" className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
              I am covering
            </h3>
            <DelegationList rows={incoming} direction="incoming" revoking={false} />
          </section>
        </>
      )}

      <ConfirmDialog
        open={revokingId !== null}
        onOpenChange={(open) => { if (!open) setRevokingId(null); }}
        title="Revoke this delegation?"
        description="Your delegate will immediately lose access to your pending approvals. Any decisions already recorded stay in the audit trail."
        confirmLabel="Revoke"
        destructive
        onConfirm={async () => {
          if (revokingId) await revoke.mutateAsync(revokingId).catch(() => undefined);
        }}
      />

      <DelegationDialog open={dialogOpen} onOpenChange={setDialogOpen} />
    </div>
  );
}

function DelegationDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        {open && <DelegationForm onClose={() => onOpenChange(false)} />}
      </DialogContent>
    </Dialog>
  );
}

function DelegationForm({ onClose }: { onClose: () => void }) {
  const optionsQ = useApprovalDelegationOptions({ enabled: true });
  const create = useCreateApprovalDelegation({ onSuccess: onClose });
  const [delegateUserId, setDelegateUserId] = useState("");
  const [module, setModule] = useState(ALL_MODULES);
  const [startsAt, setStartsAt] = useState(today());
  const [endsAt, setEndsAt] = useState(plusDays(7));
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);

  const users = optionsQ.data?.users ?? [];
  const modules = optionsQ.data?.modules ?? [];

  function submit() {
    if (!delegateUserId) {
      setError("Choose who should cover your approvals.");
      return;
    }
    if (!startsAt || !endsAt) {
      setError("Choose the start and end dates.");
      return;
    }
    if (endsAt < startsAt) {
      setError("The end date must be on or after the start date.");
      return;
    }
    setError(null);
    create.mutate({
      delegateUserId,
      module: module === ALL_MODULES ? null : module,
      note: note.trim() || null,
      startsAt: `${startsAt}T00:00:00`,
      endsAt: `${endsAt}T23:59:59`,
    });
  }

  return (
    <>
      <DialogHeader>
        <DialogTitle>Delegate approvals</DialogTitle>
        <DialogDescription>
          While this is active, your pending steps also appear in your delegate&apos;s Inbox.
        </DialogDescription>
      </DialogHeader>

      {optionsQ.isError ? (
        <InlineErrorMessage
          message={optionsQ.error instanceof Error ? optionsQ.error.message : "Could not load the delegate list."}
          error={optionsQ.error}
          onRetry={() => void optionsQ.refetch()}
        />
      ) : (
        <div className="space-y-3">
          <div className="space-y-1.5">
            <Label htmlFor="delegation-delegate" id="delegation-delegate-label">Delegate</Label>
            <Select value={delegateUserId} onValueChange={setDelegateUserId}>
              <SelectTrigger id="delegation-delegate" className="w-full" aria-labelledby="delegation-delegate-label">
                <SelectValue placeholder={optionsQ.isLoading ? "Loading users…" : "Choose a colleague"} />
              </SelectTrigger>
              <SelectContent>
                {users.map((user) => (
                  <SelectItem key={user.id} value={user.id}>
                    {user.email} · {user.role}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="delegation-start">From</Label>
              <Input id="delegation-start" type="date" value={startsAt} onChange={(e) => setStartsAt(e.target.value)} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="delegation-end">Until</Label>
              <Input id="delegation-end" type="date" value={endsAt} onChange={(e) => setEndsAt(e.target.value)} />
            </div>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="delegation-module" id="delegation-module-label">Applies to</Label>
            <Select value={module} onValueChange={setModule}>
              <SelectTrigger id="delegation-module" className="w-full" aria-labelledby="delegation-module-label">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL_MODULES}>All approvals</SelectItem>
                {modules.map((option) => (
                  <SelectItem key={option.value} value={option.value}>
                    {option.label}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="delegation-note">Note (optional)</Label>
            <Textarea
              id="delegation-note"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="e.g. At a conference, back Monday"
              rows={2}
            />
          </div>

          {error && <p className="text-xs text-danger">{error}</p>}
        </div>
      )}

      <DialogFooter>
        <Button variant="outline" onClick={onClose}>Cancel</Button>
        <Button loading={create.isPending} disabled={optionsQ.isError} onClick={submit}>
          Save delegation
        </Button>
      </DialogFooter>
    </>
  );
}
