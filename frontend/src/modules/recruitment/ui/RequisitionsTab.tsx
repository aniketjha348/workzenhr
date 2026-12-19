"use client";

// Recruitment — Requisitions tab (issue #112). A requisition is a headcount
// request with a budget: it starts PENDING and only an APPROVED one creates
// the linked job opening (approval is the backend transition). The register
// also lets a pending request be edited or rejected, and an approved one be
// closed once the opening is handled.

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ClipboardList, Pencil, Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { fmtDate, fmtDateTime, inr } from "@/shared/utils/format";
import type { RequisitionDTO } from "@/modules/recruitment/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";

export const REQUISITIONS_URL = "/api/v1/tenant/recruitment/requisitions";
const REQUISITIONS_QUERY_KEY = ["recruitment-requisitions"] as const;

interface RequisitionForm {
  title: string;
  departmentId: string;
  headcount: string;
  budgetMax: string;
  notes: string;
}

const EMPTY_FORM: RequisitionForm = {
  title: "",
  departmentId: "",
  headcount: "1",
  budgetMax: "",
  notes: "",
};

export function RequisitionsTab({ canWrite }: { canWrite: boolean }) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canReadOrg = hasPerm(permissions, "org:read");
  const [editing, setEditing] = useState<RequisitionDTO | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [rejecting, setRejecting] = useState<RequisitionDTO | null>(null);
  const [closing, setClosing] = useState<RequisitionDTO | null>(null);

  const requisitionsQ = useQuery({
    queryKey: REQUISITIONS_QUERY_KEY,
    queryFn: () => api.get<{ rows: RequisitionDTO[] }>(REQUISITIONS_URL),
  });
  const departmentsQ = useQuery({
    queryKey: ["departments"],
    queryFn: () => api.get<{ departments: { id: string; name: string }[] }>("/api/v1/tenant/organization"),
    enabled: canReadOrg && canWrite,
  });
  const departments = departmentsQ.data?.departments ?? [];

  const invalidate = () => {
    void qc.invalidateQueries({ queryKey: REQUISITIONS_QUERY_KEY });
    void qc.invalidateQueries({ queryKey: ["recruitment-jobs"] });
  };

  const approve = useMutation({
    mutationFn: (id: string) => api.post(`${REQUISITIONS_URL}/${id}/approve`, {}),
    onSuccess: () => {
      toast.success("Requisition approved — the job opening was created.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const reject = useMutation({
    mutationFn: ({ id, note }: { id: string; note: string }) =>
      api.post(`${REQUISITIONS_URL}/${id}/reject`, { decisionNote: note.trim() || null }),
    onSuccess: () => {
      toast.success("Requisition rejected.");
      setRejecting(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const close = useMutation({
    mutationFn: (id: string) => api.post(`${REQUISITIONS_URL}/${id}/close`, {}),
    onSuccess: () => {
      toast.success("Requisition closed.");
      setClosing(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = requisitionsQ.data?.rows ?? [];

  const columns: Column<RequisitionDTO>[] = [
    {
      key: "request",
      header: "Request",
      render: (r) => (
        <div className="min-w-0">
          <p className="truncate font-medium">{r.title}</p>
          <p className="truncate text-xs text-muted-foreground">
            {r.headcount} headcount · {r.budgetMax != null ? `${inr(r.budgetMax, { compact: true })} budget` : "no budget"}
            {r.requestedBy ? ` · asked by ${r.requestedBy}` : ""}
          </p>
          {r.notes && <p className="mt-0.5 line-clamp-1 text-xs text-muted-foreground">{r.notes}</p>}
        </div>
      ),
    },
    {
      key: "status",
      header: "Status",
      render: (r) => (
        <div className="space-y-1">
          <StatusBadge value={r.status} />
          {r.decidedAt && (
            <p className="text-xs text-muted-foreground">
              {r.status === "REJECTED" ? "Rejected" : "Decided"} {fmtDateTime(r.decidedAt)}
              {r.decidedBy ? ` · ${r.decidedBy}` : ""}
            </p>
          )}
          {r.decisionNote && (
            <p className="line-clamp-1 max-w-44 text-xs text-muted-foreground" title={r.decisionNote}>
              “{r.decisionNote}”
            </p>
          )}
        </div>
      ),
    },
    {
      key: "opening",
      header: "Opening",
      render: (r) =>
        r.jobOpeningId ? (
          <span className="text-sm">{r.jobOpeningTitle ?? r.jobOpeningId}</span>
        ) : (
          <span className="text-muted-foreground">Created on approval</span>
        ),
    },
    {
      key: "created",
      header: "Requested",
      render: (r) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(r.createdAt)}</span>,
    },
    {
      key: "actions",
      header: "",
      className: "min-w-44",
      render: (r) => (
        <div className="flex flex-wrap items-center justify-end gap-1.5">
          {canWrite && r.status === "PENDING" && (
            <>
              <Button variant="outline" size="sm" onClick={() => approve.mutate(r.id)} disabled={approve.isPending}>
                Approve
              </Button>
              <Button variant="ghost" size="sm" className="text-danger" onClick={() => setRejecting(r)}>
                Reject
              </Button>
              <Button
                variant="ghost"
                size="sm"
                onClick={() => {
                  setEditing(r);
                  setDialogOpen(true);
                }}
              >
                <Pencil className="mr-1 h-3.5 w-3.5" /> Edit
              </Button>
            </>
          )}
          {canWrite && r.status === "APPROVED" && (
            <Button variant="ghost" size="sm" onClick={() => setClosing(r)}>
              Close request
            </Button>
          )}
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="max-w-2xl text-sm text-muted-foreground">
          Headcount requests with a budget. Approval creates the job opening with the requested openings and salary
          ceiling; nothing is posted publicly until the opening is Open.
        </p>
        {canWrite && (
          <Button
            onClick={() => {
              setEditing(null);
              setDialogOpen(true);
            }}
          >
            <Plus className="mr-1.5 h-4 w-4" /> New requisition
          </Button>
        )}
      </div>

      {requisitionsQ.error ? (
        <InlineErrorMessage
          message={requisitionsQ.error.message}
          error={requisitionsQ.error}
          onRetry={() => void requisitionsQ.refetch()}
        />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={requisitionsQ.isLoading}
          rowKey={(r) => r.id}
          compact
          emptyState={
            <EmptyState
              icon={ClipboardList}
              title="No requisitions yet"
              description="Raise a headcount request; once approved it becomes a job opening."
              action={
                canWrite ? (
                  <Button onClick={() => { setEditing(null); setDialogOpen(true); }}>
                    <Plus className="mr-1.5 h-4 w-4" /> New requisition
                  </Button>
                ) : undefined
              }
            />
          }
        />
      )}

      <RequisitionDialog
        key={dialogOpen ? editing?.id ?? "new" : "closed"}
        open={dialogOpen}
        requisition={editing}
        departments={departments}
        canReadDepartments={canReadOrg}
        onOpenChange={setDialogOpen}
        onSaved={invalidate}
      />

      <RejectDialog
        key={rejecting?.id ?? "closed"}
        requisition={rejecting}
        loading={reject.isPending}
        onOpenChange={(open) => !open && setRejecting(null)}
        onSubmit={(note) => rejecting && reject.mutate({ id: rejecting.id, note })}
      />

      <ConfirmDialog
        open={Boolean(closing)}
        onOpenChange={(open) => !open && setClosing(null)}
        title={`Close the requisition for ${closing?.title ?? "this role"}?`}
        description="Closes the request only; the job opening keeps its own status."
        confirmLabel="Close request"
        onConfirm={async () => {
          if (closing) await close.mutateAsync(closing.id).catch(() => undefined);
        }}
      />
    </div>
  );
}

function RequisitionDialog({
  open,
  requisition,
  departments,
  canReadDepartments,
  onOpenChange,
  onSaved,
}: {
  open: boolean;
  requisition: RequisitionDTO | null;
  departments: { id: string; name: string }[];
  canReadDepartments: boolean;
  onOpenChange: (open: boolean) => void;
  onSaved: () => void;
}) {
  const [form, setForm] = useState<RequisitionForm>(() =>
    requisition
      ? {
          title: requisition.title,
          departmentId: requisition.departmentId ?? "",
          headcount: String(requisition.headcount),
          budgetMax: requisition.budgetMax != null ? String(requisition.budgetMax) : "",
          notes: requisition.notes ?? "",
        }
      : EMPTY_FORM
  );

  const mutation = useMutation({
    mutationFn: () => {
      const body = {
        title: form.title.trim(),
        departmentId: form.departmentId || null,
        headcount: Math.max(1, Number(form.headcount) || 1),
        budgetMax: form.budgetMax ? Number(form.budgetMax) : null,
        notes: form.notes.trim() || null,
      };
      return requisition
        ? api.patch(`${REQUISITIONS_URL}/${requisition.id}`, body)
        : api.post(REQUISITIONS_URL, body);
    },
    onSuccess: () => {
      toast.success(requisition ? "Requisition updated." : "Requisition requested.");
      onSaved();
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open={open} onOpenChange={(next) => !mutation.isPending && onOpenChange(next)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{requisition ? "Edit requisition" : "New requisition"}</DialogTitle>
          <DialogDescription>
            {requisition
              ? "Only pending requisitions can be edited."
              : "A headcount request with a budget. It starts Pending and becomes a job opening when approved."}
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="req-title">Role title</Label>
            <Input
              id="req-title"
              value={form.title}
              onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))}
              placeholder="e.g. Backend Engineer"
            />
          </div>
          <div className="space-y-1.5">
            <Label id="req-dept-label">Department</Label>
            <Select
              value={form.departmentId || "NONE"}
              onValueChange={(value) => setForm((f) => ({ ...f, departmentId: value === "NONE" ? "" : value }))}
            >
              <SelectTrigger aria-labelledby="req-dept-label" className="w-full">
                <SelectValue placeholder={canReadDepartments ? "Select a department" : "Requires org:read"} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="NONE">No department</SelectItem>
                {departments.map((d) => (
                  <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="req-headcount">Headcount</Label>
            <Input
              id="req-headcount"
              type="number"
              min={1}
              max={500}
              className="tabular-nums"
              value={form.headcount}
              onChange={(e) => setForm((f) => ({ ...f, headcount: e.target.value }))}
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="req-budget">Monthly budget ceiling (₹)</Label>
            <Input
              id="req-budget"
              type="number"
              min={0}
              inputMode="numeric"
              className="tabular-nums"
              value={form.budgetMax}
              onChange={(e) => setForm((f) => ({ ...f, budgetMax: e.target.value }))}
              placeholder="e.g. 150000"
            />
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="req-notes">Notes</Label>
            <Textarea
              id="req-notes"
              rows={3}
              value={form.notes}
              onChange={(e) => setForm((f) => ({ ...f, notes: e.target.value }))}
              placeholder="Business case, backfill vs new headcount, urgency…"
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton
            loading={mutation.isPending}
            disabled={form.title.trim().length < 2}
            onClick={() => mutation.mutate()}
          >
            {requisition ? "Save changes" : "Request headcount"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function RejectDialog({
  requisition,
  loading,
  onOpenChange,
  onSubmit,
}: {
  requisition: RequisitionDTO | null;
  loading: boolean;
  onOpenChange: (open: boolean) => void;
  onSubmit: (note: string) => void;
}) {
  const [note, setNote] = useState("");
  const open = Boolean(requisition);
  return (
    <Dialog open={open} onOpenChange={(next) => !loading && onOpenChange(next)}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Reject requisition</DialogTitle>
          <DialogDescription>
            {requisition ? `${requisition.title} · ${requisition.headcount} headcount` : ""} — the requester sees your
            note.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-1.5">
          <Label htmlFor="req-reject-note">Reason (optional)</Label>
          <Textarea
            id="req-reject-note"
            rows={3}
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="e.g. Budget frozen this quarter"
          />
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={loading} onClick={() => onSubmit(note)}>Reject request</MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
