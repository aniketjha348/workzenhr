"use client";

// Payroll — "Pay groups" tab (payroll:read_all; mutations payroll:process).
// Slice F10: admin for pay groups that scope a run to the employees matching
// one criterion. Contract = backend slice R1 (`PayrollPayGroupController`):
//   GET    /api/v1/tenant/payroll/pay-groups          -> bare array (unwrapped)
//   POST   /api/v1/tenant/payroll/pay-groups          {name,criteriaType,criteriaValue,isActive?}
//   PATCH  /api/v1/tenant/payroll/pay-groups/{id}     same fields, non-null applied
//   PATCH  /api/v1/tenant/payroll/pay-groups/{id}     {isActive:false} (deactivate)
// All four criterion types are creatable: EMPLOYEE_TYPE resolves since
// Wave S4 via the payroll profile's employmentType field
// (`PayGroupMembershipResolver.requireCreatableType` accepts LOCATION /
// DEPARTMENT / EMPLOYEE_TYPE / REPORTING_TAG).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { PayGroupCriteriaType, PayGroupDTO } from "@/modules/payroll/types";
import { fmtDate } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { MutButton } from "@/components/shared/MutButton";
import { FormDialog } from "@/components/shared/FormDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";

const CRITERIA_OPTIONS: { value: PayGroupCriteriaType; label: string; placeholder: string }[] = [
  { value: "LOCATION", label: "Location", placeholder: "e.g. Bengaluru" },
  { value: "DEPARTMENT", label: "Department", placeholder: "e.g. Engineering" },
  { value: "EMPLOYEE_TYPE", label: "Employment type", placeholder: "e.g. FULL_TIME" },
  { value: "REPORTING_TAG", label: "Reporting tag", placeholder: "e.g. cost-centre-42" },
];

/** Display labels for every stored type. */
export const PAY_GROUP_CRITERIA_LABELS: Record<string, string> = {
  LOCATION: "Location",
  DEPARTMENT: "Department",
  EMPLOYEE_TYPE: "Employment type",
  REPORTING_TAG: "Reporting tag",
};

export function isPayGroupActive(g: PayGroupDTO): boolean {
  // Backend: null isActive on create means active; only explicit false is off.
  return g.isActive !== false;
}

const EMPTY_GROUPS: PayGroupDTO[] = [];
const groupRowKey = (g: PayGroupDTO) => g.id;

type PayGroupListPayload = ListResponse<PayGroupDTO> | PayGroupDTO[] | { payGroups?: PayGroupDTO[] };

export const PAY_GROUPS_QUERY_KEY = ["payroll", "pay-groups"] as const;

/** Shared loader (runs list name lookup, run detail, new-run dialog all
 *  read the same cache entry). The backend returns a bare array; the
 *  normalizer also tolerates paged/wrapped shapes. */
export async function loadPayGroups(): Promise<PayGroupDTO[]> {
  const payload = await api.get<PayGroupListPayload>("/api/v1/tenant/payroll/pay-groups");
  return normalizePayGroupList(payload);
}

export function normalizePayGroupList(payload: PayGroupListPayload | null | undefined): PayGroupDTO[] {
  if (!payload) return EMPTY_GROUPS;
  if (Array.isArray(payload)) return payload;
  const structural = payload as { rows?: unknown; payGroups?: unknown };
  if (Array.isArray(structural.rows)) return structural.rows as PayGroupDTO[];
  if (Array.isArray(structural.payGroups)) return structural.payGroups as PayGroupDTO[];
  return EMPTY_GROUPS;
}

interface GroupForm {
  name: string;
  criteriaType: PayGroupCriteriaType;
  criteriaValue: string;
}

const EMPTY_FORM: GroupForm = { name: "", criteriaType: "LOCATION", criteriaValue: "" };

export function PayGroupsTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<PayGroupDTO | null>(null);

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: PAY_GROUPS_QUERY_KEY,
    queryFn: loadPayGroups,
  });
  const groups = useMemo(() => data ?? EMPTY_GROUPS, [data]);
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const invalidate = () => qc.invalidateQueries({ queryKey: ["payroll", "pay-groups"] });

  const create = useMutation({
    mutationFn: (form: GroupForm) =>
      api.post("/api/v1/tenant/payroll/pay-groups", {
        name: form.name.trim(),
        criteriaType: form.criteriaType,
        criteriaValue: form.criteriaValue.trim(),
      }),
    onSuccess: () => {
      toast.success("Pay group created.");
      setDialogOpen(false);
      setEditing(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const update = useMutation({
    mutationFn: ({ id, form }: { id: string; form: GroupForm }) =>
      api.patch(`/api/v1/tenant/payroll/pay-groups/${id}`, {
        name: form.name.trim(),
        criteriaType: form.criteriaType,
        criteriaValue: form.criteriaValue.trim(),
      }),
    onSuccess: () => {
      toast.success("Pay group updated.");
      setDialogOpen(false);
      setEditing(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const setActive = useMutation({
    mutationFn: ({ id, active }: { id: string; active: boolean }) =>
      api.patch(`/api/v1/tenant/payroll/pay-groups/${id}`, { isActive: active }),
    onSuccess: (_res, vars) => {
      toast.success(vars.active ? "Pay group reactivated." : "Pay group deactivated — it can no longer be picked for new runs.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const openCreate = useCallback(() => {
    setEditing(null);
    setDialogOpen(true);
  }, []);
  const openEdit = useCallback((g: PayGroupDTO) => {
    setEditing(g);
    setDialogOpen(true);
  }, []);

  const columns = useMemo<Column<PayGroupDTO>[]>(() => {
    const cols: Column<PayGroupDTO>[] = [
      { key: "name", header: "Name", render: (g) => <span className="font-medium">{g.name}</span> },
      {
        key: "criteria",
        header: "Criteria",
        render: (g) => (
          <span className="inline-flex flex-wrap items-center gap-2">
            <Badge variant="outline">{PAY_GROUP_CRITERIA_LABELS[g.criteriaType] ?? g.criteriaType}</Badge>
            <span className="text-muted-foreground">{g.criteriaValue}</span>
          </span>
        ),
      },
      {
        key: "status",
        header: "Status",
        render: (g) =>
          isPayGroupActive(g) ? (
            <Badge variant="outline" className="bg-success-subtle text-success dark:bg-success-subtle dark:text-success">Active</Badge>
          ) : (
            <Badge variant="outline" className="bg-neutral-subtle text-muted-foreground dark:bg-neutral-subtle dark:text-muted-foreground">Inactive</Badge>
          ),
      },
      {
        key: "createdAt",
        header: "Created",
        render: (g) => <span className="text-muted-foreground">{g.createdAt ? fmtDate(g.createdAt.slice(0, 10)) : "—"}</span>,
      },
    ];
    if (canProcess) {
      cols.push({
        key: "actions",
        header: "",
        className: "w-44 text-right",
        render: (g) => (
          <span className="inline-flex gap-2">
            <Button variant="outline" size="sm" className="h-7" onClick={() => openEdit(g)}>
              Edit
            </Button>
            {isPayGroupActive(g) ? (
              <Button
                variant="outline"
                size="sm"
                className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                disabled={setActive.isPending}
                onClick={() => setActive.mutate({ id: g.id, active: false })}
              >
                Deactivate
              </Button>
            ) : (
              <Button
                variant="outline"
                size="sm"
                className="h-7"
                disabled={setActive.isPending}
                onClick={() => setActive.mutate({ id: g.id, active: true })}
              >
                Reactivate
              </Button>
            )}
          </span>
        ),
      });
    }
    return cols;
  }, [canProcess, openEdit, setActive]);

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          Groups scope a run to employees matching one criterion. Runs without a group cover all employees.
        </p>
        {canProcess && (
          <Button onClick={openCreate}>
            <Plus className="mr-1.5 h-4 w-4" /> New pay group
          </Button>
        )}
      </div>

      <DataTable
        columns={columns}
        rows={groups}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={groupRowKey}
        compact
        emptyTitle="No pay groups yet"
        emptyDescription={canProcess ? "Create the first group to scope runs by location, department, employment type or reporting tag." : "Pay groups appear once payroll processing creates them."}
      />

      <PayGroupDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        editing={editing}
        loading={create.isPending || update.isPending}
        onSave={(form) => (editing ? update.mutate({ id: editing.id, form }) : create.mutate(form))}
      />
    </div>
  );
}

function PayGroupDialog({
  open,
  onOpenChange,
  editing,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  editing: PayGroupDTO | null;
  loading: boolean;
  onSave: (form: GroupForm) => void;
}) {
  const [form, setForm] = useState<GroupForm>(EMPTY_FORM);
  // Dirty baseline for the discard guard: the form as seeded on open.
  const [baseline, setBaseline] = useState(() => JSON.stringify(EMPTY_FORM));

  // Reset on open (guarded render-phase re-seed, SalaryStructures pattern).
  const seedKey = open ? editing?.id ?? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const next: GroupForm = editing
          ? {
              name: editing.name,
              criteriaType: (CRITERIA_OPTIONS.some((o) => o.value === editing.criteriaType)
                ? editing.criteriaType
                : "LOCATION") as PayGroupCriteriaType,
              criteriaValue: editing.criteriaValue,
            }
          : EMPTY_FORM;
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }
  const dirty = JSON.stringify(form) !== baseline;

  const valid = form.name.trim().length > 0 && form.criteriaValue.trim().length > 0;
  const placeholder = CRITERIA_OPTIONS.find((o) => o.value === form.criteriaType)?.placeholder;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={editing ? "Edit pay group" : "New pay group"}
      description="Employees matching the criterion are included when a run is created for this group."
      maxWidth="md"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="pay-group-name">Name</Label>
            <Input id="pay-group-name" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="e.g. Bengaluru — Engineering" />
          </div>
          <div className="space-y-1.5">
            <Label id="pay-group-criteria-label">Criteria type</Label>
            <Select value={form.criteriaType} onValueChange={(v) => setForm({ ...form, criteriaType: v as PayGroupCriteriaType })}>
              <SelectTrigger id="pay-group-criteria" aria-labelledby="pay-group-criteria-label" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {CRITERIA_OPTIONS.map((o) => (
                  <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="pay-group-criteria-value">Criteria value</Label>
            <Input id="pay-group-criteria-value" value={form.criteriaValue} onChange={(e) => setForm({ ...form, criteriaValue: e.target.value })} placeholder={placeholder} />
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>
            {editing ? "Save changes" : "Create pay group"}
          </FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
