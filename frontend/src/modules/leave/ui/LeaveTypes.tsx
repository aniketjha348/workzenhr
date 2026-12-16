"use client";

// Leave — "Types" tab (leave:manage_types). Leave type configuration: quota,
// paid/approval/carry-forward flags and a fixed color palette.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, Minus, Pencil, Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { ColorDot } from "@/components/shared/ColorDot";
import { leaveColor } from "./leave-colors";
import { formatLeaveDays } from "./leave-format";
import type { LeaveTypeRow } from "@/modules/leave/types";
import { TypeDialog } from "./LeaveTypeDialog";
import { serializeEligibilityJson, type AccrualLeaveTypeRow, type TypeForm } from "./leave-type-form";
import { LeaveBlackoutsSection } from "./LeaveBlackouts";

const EMPTY_LEAVE_TYPE_ROWS: AccrualLeaveTypeRow[] = [];
const leaveTypeRowKey = (t: AccrualLeaveTypeRow) => t.id;

export function LeaveTypesTab() {
  const qc = useQueryClient();
  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["leave", "types"],
    queryFn: () => api.get<ListResponse<AccrualLeaveTypeRow>>("/api/v1/tenant/leave/types"),
  });
  const rows = useMemo(() => data?.rows ?? EMPTY_LEAVE_TYPE_ROWS, [data]);
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const [editing, setEditing] = useState<AccrualLeaveTypeRow | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [deleting, setDeleting] = useState<LeaveTypeRow | null>(null);

  const save = useMutation({
    mutationFn: (form: TypeForm) => {
      const body = {
        name: form.name.trim(),
        code: form.code.trim() || null,
        annualQuota: Number(form.annualQuota) || 0,
        isPaid: form.isPaid,
        requiresApproval: form.requiresApproval,
        carryForward: form.carryForward,
        accrualModel: form.accrualModel,
        accrualAmount: Math.max(0, Number(form.accrualAmount) || 0),
        accrualCeiling: form.accrualCeiling.trim()
          ? Math.max(0, Number(form.accrualCeiling) || 0)
          : null,
        colorKey: form.colorKey,
        // V16 policy layer. eligibilityJson is always sent ("" = unrestricted
        // on create, clears the restriction on patch — see the serializer).
        // `futureAccrualAdjust` is deliberately omitted: the backend persists
        // it as a no-op, so the UI must not present it as functional.
        eligibilityJson: serializeEligibilityJson(form.eligibility),
        sandwichPolicy: form.sandwichPolicy,
        sandwichMaxDays: form.sandwichMaxDays.trim()
          ? Math.max(0, Math.trunc(Number(form.sandwichMaxDays)) || 0)
          : null,
        encashmentEligible: form.encashmentEligible,
        encashmentMinBalanceDays: form.encashmentMinBalanceDays.trim()
          ? Math.max(0, Number(form.encashmentMinBalanceDays) || 0)
          : null,
        encashmentMaxDays: form.encashmentMaxDays.trim()
          ? Math.max(0, Number(form.encashmentMaxDays) || 0)
          : null,
        carryForwardExpiryMonths: form.carryForwardExpiryMonths.trim()
          ? Math.max(0, Math.trunc(Number(form.carryForwardExpiryMonths)) || 0)
          : null,
        allowNegativeBalance: form.allowNegativeBalance,
      };
      return editing
        ? api.patch(`/api/v1/tenant/leave/types/${editing.id}`, body)
        : api.post("/api/v1/tenant/leave/types", body);
    },
    onSuccess: () => {
      toast.success(editing ? "Leave type updated." : "Leave type created.");
      setDialogOpen(false);
      qc.invalidateQueries({ queryKey: ["leave"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/leave/types/${id}`),
    onSuccess: () => {
      toast.success("Leave type deleted.");
      setDeleting(null);
      qc.invalidateQueries({ queryKey: ["leave"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = useMemo<Column<AccrualLeaveTypeRow>[]>(() => [
    {
      key: "name",
      header: "Type",
      render: (t) => (
        <span className="inline-flex items-center gap-2 font-medium">
          <ColorDot color={leaveColor(t.colorKey)} /> {t.name}
        </span>
      ),
    },
    { key: "code", header: "Code", render: (t) => t.code ?? "—" },
    { key: "quota", header: "Annual quota", render: (t) => <span className="tabular-nums">{formatLeaveDays(t.annualQuota)} days</span> },
    { key: "isPaid", header: "Paid", render: (t) => <BoolMark value={t.isPaid} /> },
    { key: "requiresApproval", header: "Approval", render: (t) => <BoolMark value={t.requiresApproval} /> },
    { key: "carryForward", header: "Carry forward", render: (t) => <BoolMark value={t.carryForward} /> },
    {
      key: "policy",
      header: "Policy",
      render: (t) => {
        const badges: string[] = [];
        if (t.encashmentEligible) badges.push("Encashable");
        if (t.sandwichPolicy && t.sandwichPolicy !== "NONE") badges.push("Sandwich rule");
        if (t.allowNegativeBalance) badges.push("Negative allowed");
        return badges.length ? (
          <span className="flex flex-wrap gap-1">
            {badges.map((b) => (
              <Badge key={b} variant="outline" className="text-xs">{b}</Badge>
            ))}
          </span>
        ) : (
          <span className="text-muted-foreground">—</span>
        );
      },
    },
    {
      key: "actions",
      header: "",
      className: "w-24 text-right",
      render: (t) => (
        <div className="flex justify-end gap-1">
          <Button
            variant="ghost"
            size="icon"
            className="h-8 w-8"
            aria-label={`Edit ${t.name}`}
            onClick={() => {
              setEditing(t);
              setDialogOpen(true);
            }}
          >
            <Pencil className="h-4 w-4" />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            className="h-8 w-8 text-danger hover:text-danger dark:text-danger"
            aria-label={`Delete ${t.name}`}
            onClick={() => setDeleting(t)}
          >
            <Trash2 className="h-4 w-4" />
          </Button>
        </div>
      ),
    },
  ], [setEditing, setDialogOpen, setDeleting]);

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          Types drive balances, day counting and the team calendar color coding.
        </p>
        <Button
          onClick={() => {
            setEditing(null);
            setDialogOpen(true);
          }}
        >
          <Plus className="mr-1.5 h-4 w-4" /> Add type
        </Button>
      </div>

      <DataTable columns={columns} rows={rows} loading={isLoading} error={isError} onRetry={handleRetry} rowKey={leaveTypeRowKey} compact />

      <LeaveBlackoutsSection />

      <TypeDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        type={editing}
        loading={save.isPending}
        onSave={(form) => save.mutate(form)}
      />

      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(open) => !open && setDeleting(null)}
        title={`Delete "${deleting?.name ?? ""}"?`}
        description="Existing requests and balances keep their history; the type disappears from new applications."
        confirmLabel="Delete type"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}

function BoolMark({ value }: { value: boolean }) {
  return value ? (
    <Badge variant="outline" className="bg-success-subtle text-success dark:bg-success-subtle dark:text-success">
      <Check className="h-3 w-3" aria-hidden="true" />
      <span className="sr-only">Yes</span>
    </Badge>
  ) : (
    <span className="inline-flex text-muted-foreground">
      <Minus className="h-3.5 w-3.5" aria-hidden="true" />
      <span className="sr-only">No</span>
    </span>
  );
}
