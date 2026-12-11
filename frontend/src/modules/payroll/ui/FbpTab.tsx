"use client";

// Payroll — "FBP plans" tab (payroll:read_all; mutations payroll:process,
// enforced server-side — the gating here is visual only).
// Slice F6: admin for flexible benefit plans and their employee
// allocations. Contract = backend slice R2 (`FbpController`):
//   GET    /api/v1/tenant/payroll/fbp-plans                          -> bare array
//   POST   /api/v1/tenant/payroll/fbp-plans                          {name,description,isActive?,components[]}
//   PATCH  /api/v1/tenant/payroll/fbp-plans/{id}                     same fields, non-null applied;
//                                                                      components replaces heads wholesale
//   PATCH  /api/v1/tenant/payroll/fbp-plans/{id}                     {isActive:false} (deactivate)
//   DELETE /api/v1/tenant/payroll/fbp-plans/{id}
//   GET    /api/v1/tenant/payroll/fbp-plans/{id}/allocations?employeeId=&financialYear=
//   POST   /api/v1/tenant/payroll/fbp-plans/{id}/allocations         {employeeId,componentId,monthlyAmount,financialYear} (upsert)
//   DELETE /api/v1/tenant/payroll/fbp-plans/{id}/allocations/{allocationId}
//   GET    /api/v1/tenant/payroll/salary-components                  -> bare array (head picker)
// Over-limit / restrict-override violations are 400s server-side; the
// dialogs mirror them as inline warnings and surface server messages
// verbatim via toast.
// Slice F11 adds the proof review queue below (`./FbpProofs`): employee
// proofs for reimbursement heads (landed T1 `FbpProofController`),
// approve (approvedAmount defaults to claimed) / reject-with-note,
// gated `payroll:process` visually.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type {
  EmployeeFbpAllocationDTO, FbpPlanComponentInput, FbpPlanDTO, SalaryComponentDTO,
} from "@/modules/payroll/types";
import { currentFinancialYear } from "@/modules/payroll/calculators/financial-year";
import {
  FBP_PROOF_STATUSES, FbpProofReviewSection, proofStatusLabel, useFbpProofQueue,
} from "./FbpProofs";
import { fmtDate, inr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { EmptyState } from "@/components/shared/EmptyState";
import { MutButton } from "@/components/shared/MutButton";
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

import {
  EMPTY_ALLOCATIONS, EMPTY_COMPONENTS, EMPTY_EMPLOYEES, EMPTY_PLANS,
  FBP_ALLOCATIONS_QUERY_KEY, FBP_PLANS_QUERY_KEY,
  allocationRowKey, blankHead, fbpAmountWarning, isFbpPlanActive,
  loadFbpPlans, loadSalaryComponents, normalizeFbpList, planRowKey,
  salaryComponentLabel, toHeadInputs,
} from "./fbp-helpers";
import type { AllocationForm, HeadForm, PlanForm } from "./fbp-helpers";

// Re-exported for EssFbpCard and other consumers whose import path is
// pinned to this module: the implementations now live in fbp-helpers.ts.
export {
  FBP_PLANS_QUERY_KEY, fbpAmountWarning, isFbpPlanActive, loadFbpPlans, normalizeFbpList,
} from "./fbp-helpers";

export function FbpTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();

  const [dialogOpen, setDialogOpen] = useState(false);
  const [editingPlan, setEditingPlan] = useState<FbpPlanDTO | null>(null);
  const [deletingPlan, setDeletingPlan] = useState<FbpPlanDTO | null>(null);

  const [allocPlanId, setAllocPlanId] = useState("");
  const [allocEmployeeId, setAllocEmployeeId] = useState("");
  const [allocFy, setAllocFy] = useState(currentFinancialYear());
  const [allocDialogOpen, setAllocDialogOpen] = useState(false);
  const [editingAlloc, setEditingAlloc] = useState<EmployeeFbpAllocationDTO | null>(null);
  const [deletingAlloc, setDeletingAlloc] = useState<EmployeeFbpAllocationDTO | null>(null);

  const plansQ = useQuery({ queryKey: FBP_PLANS_QUERY_KEY, queryFn: loadFbpPlans });
  const plans = useMemo(() => plansQ.data ?? EMPTY_PLANS, [plansQ.data]);

  const componentsQ = useQuery({
    queryKey: ["payroll", "salary-components"],
    queryFn: loadSalaryComponents,
    staleTime: 5 * 60_000,
  });
  const components = useMemo(() => componentsQ.data ?? EMPTY_COMPONENTS, [componentsQ.data]);
  const componentById = useMemo(() => {
    const map = new Map<string, SalaryComponentDTO>();
    for (const c of components) map.set(c.id, c);
    return map;
  }, [components]);

  const employeesQ = useQuery({
    queryKey: ["tm", "employees", "options"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
    staleTime: 5 * 60_000,
  });
  const employees = useMemo(() => employeesQ.data?.rows ?? EMPTY_EMPLOYEES, [employeesQ.data]);
  const employeeLabelById = useMemo(() => {
    const map = new Map<string, string>();
    for (const e of employees) map.set(e.id, `${e.name} (${e.employeeCode})`);
    return map;
  }, [employees]);

  const selectedPlan = plans.find((p) => p.id === allocPlanId) ?? null;
  const fyParam = allocFy.trim();

  const allocationsQ = useQuery({
    queryKey: [...FBP_ALLOCATIONS_QUERY_KEY, allocPlanId, allocEmployeeId, fyParam],
    queryFn: async () => {
      const params = new URLSearchParams({ employeeId: allocEmployeeId });
      if (fyParam) params.set("financialYear", fyParam);
      return normalizeFbpList<EmployeeFbpAllocationDTO>(
        await api.get<unknown>(`/api/v1/tenant/payroll/fbp-plans/${allocPlanId}/allocations?${params.toString()}`),
      );
    },
    enabled: !!allocPlanId && !!allocEmployeeId,
  });
  const allocations = useMemo(() => allocationsQ.data ?? EMPTY_ALLOCATIONS, [allocationsQ.data]);

  // F11/F14: reimbursement-head proof review queue (landed T1 contract in
  // FbpProofs header); `payroll:process` gates review actions visually
  // (server-side too). F14 wires the employee/FY/status filters through
  // to the verified `employeeId`/`financialYear`/`status` query params;
  // "all" sentinels (and a blank FY) omit the param entirely. F17 adds
  // Clear filters: resets to the unfiltered state (all employees, all
  // statuses, blank FY = all years), so every param is omitted again.
  // The mount default FY (current year) therefore counts as an active
  // filter and shows Clear until it is cleared.
  const [proofEmployeeId, setProofEmployeeId] = useState("all");
  const [proofStatus, setProofStatus] = useState("all");
  const [proofFy, setProofFy] = useState(currentFinancialYear());
  const proofQueue = useFbpProofQueue({
    employeeId: proofEmployeeId === "all" ? "" : proofEmployeeId,
    financialYear: proofFy,
    status: proofStatus === "all" ? "" : proofStatus,
  });
  const proofFiltersActive =
    proofEmployeeId !== "all" || proofStatus !== "all" || proofFy.trim() !== "";
  const clearProofFilters = () => {
    setProofEmployeeId("all");
    setProofStatus("all");
    setProofFy("");
  };

  const invalidatePlans = () => qc.invalidateQueries({ queryKey: FBP_PLANS_QUERY_KEY });
  const invalidateAllocations = () => qc.invalidateQueries({ queryKey: FBP_ALLOCATIONS_QUERY_KEY });

  const createPlan = useMutation({
    mutationFn: (form: PlanForm) =>
      api.post("/api/v1/tenant/payroll/fbp-plans", {
        name: form.name.trim(),
        description: form.description.trim() || null,
        components: toHeadInputs(form.heads),
      }),
    onSuccess: () => {
      toast.success("FBP plan created.");
      setDialogOpen(false);
      setEditingPlan(null);
      void invalidatePlans();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const updatePlan = useMutation({
    mutationFn: ({ id, form }: { id: string; form: PlanForm }) =>
      api.patch(`/api/v1/tenant/payroll/fbp-plans/${id}`, {
        name: form.name.trim(),
        // "" is non-null on the wire, so the backend clears the description.
        description: form.description.trim(),
        components: toHeadInputs(form.heads),
      }),
    onSuccess: () => {
      toast.success("FBP plan updated.");
      setDialogOpen(false);
      setEditingPlan(null);
      void invalidatePlans();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const setActive = useMutation({
    mutationFn: ({ id, active }: { id: string; active: boolean }) =>
      api.patch(`/api/v1/tenant/payroll/fbp-plans/${id}`, { isActive: active }),
    onSuccess: (_res, vars) => {
      toast.success(
        vars.active
          ? "FBP plan reactivated."
          : "FBP plan deactivated — it accepts no new allocations.",
      );
      void invalidatePlans();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const deletePlan = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/payroll/fbp-plans/${id}`),
    onSuccess: (_res, id) => {
      toast.success("FBP plan deleted.");
      if (id === allocPlanId) setAllocPlanId("");
      void invalidatePlans();
      void invalidateAllocations();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const upsertAllocation = useMutation({
    mutationFn: (form: AllocationForm) =>
      api.post(`/api/v1/tenant/payroll/fbp-plans/${allocPlanId}/allocations`, {
        employeeId: form.employeeId,
        componentId: form.componentId,
        monthlyAmount: Number(form.amount),
        financialYear: form.financialYear.trim(),
      }),
    onSuccess: () => {
      toast.success("Allocation saved.");
      setAllocDialogOpen(false);
      setEditingAlloc(null);
      void invalidateAllocations();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const deleteAllocation = useMutation({
    mutationFn: (allocationId: string) =>
      api.del(`/api/v1/tenant/payroll/fbp-plans/${allocPlanId}/allocations/${allocationId}`),
    onSuccess: () => {
      toast.success("Allocation deleted.");
      void invalidateAllocations();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const handleRetryPlans = useCallback(() => {
    void plansQ.refetch();
  }, [plansQ]);
  const handleRetryAllocations = useCallback(() => {
    void allocationsQ.refetch();
  }, [allocationsQ]);

  const openCreate = useCallback(() => {
    setEditingPlan(null);
    setDialogOpen(true);
  }, []);
  const openEdit = useCallback((p: FbpPlanDTO) => {
    setEditingPlan(p);
    setDialogOpen(true);
  }, []);
  const openNewAllocation = useCallback(() => {
    setEditingAlloc(null);
    setAllocDialogOpen(true);
  }, []);
  const openEditAllocation = useCallback((a: EmployeeFbpAllocationDTO) => {
    setEditingAlloc(a);
    setAllocDialogOpen(true);
  }, []);

  const componentLabelFor = useCallback(
    (a: EmployeeFbpAllocationDTO) => {
      const live = componentById.get(a.componentId);
      if (live) return salaryComponentLabel(live);
      const head = selectedPlan?.components.find((c) => c.componentId === a.componentId);
      return head?.componentKey ?? a.componentId;
    },
    [componentById, selectedPlan],
  );

  const planColumns = useMemo<Column<FbpPlanDTO>[]>(() => {
    const cols: Column<FbpPlanDTO>[] = [
      {
        key: "name",
        header: "Plan",
        render: (p) => (
          <span className="block">
            <span className="font-medium">{p.name}</span>
            {p.description && (
              <span className="block text-xs text-muted-foreground">{p.description}</span>
            )}
          </span>
        ),
      },
      {
        key: "heads",
        header: "Heads",
        render: (p) =>
          p.components.length === 0 ? (
            <span className="text-muted-foreground">No heads</span>
          ) : (
            <span className="flex flex-wrap gap-1">
              {p.components.map((h) => (
                <Badge key={h.id} variant="outline">
                  {componentById.get(h.componentId)?.key ?? h.componentKey ?? h.componentId}
                  {h.monthlyLimit != null ? ` · max ${inr(h.monthlyLimit)}` : ""}
                  {h.restrictOverride === true ? " · all-or-nothing" : ""}
                </Badge>
              ))}
            </span>
          ),
      },
      {
        key: "status",
        header: "Status",
        render: (p) =>
          isFbpPlanActive(p) ? (
            <Badge variant="outline" className="bg-success-subtle text-success dark:bg-success-subtle dark:text-success">Active</Badge>
          ) : (
            <Badge variant="outline" className="bg-neutral-subtle text-muted-foreground dark:bg-neutral-subtle dark:text-neutral-foreground">Inactive</Badge>
          ),
      },
      {
        key: "updatedAt",
        header: "Updated",
        render: (p) => (
          <span className="text-muted-foreground">{p.updatedAt ? fmtDate(p.updatedAt.slice(0, 10)) : "—"}</span>
        ),
      },
    ];
    cols.push({
      key: "actions",
      header: "",
      className: "w-64 text-right",
      render: (p) => (
        <span className="inline-flex flex-wrap justify-end gap-2">
          <Button
            variant="outline"
            size="sm"
            className="h-7"
            onClick={() => setAllocPlanId(p.id)}
          >
            Allocations
          </Button>
          {canProcess && (
            <>
              <Button variant="outline" size="sm" className="h-7" onClick={() => openEdit(p)}>
                Edit
              </Button>
              {isFbpPlanActive(p) ? (
                <Button
                  variant="outline"
                  size="sm"
                  className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                  disabled={setActive.isPending}
                  onClick={() => setActive.mutate({ id: p.id, active: false })}
                >
                  Deactivate
                </Button>
              ) : (
                <Button
                  variant="outline"
                  size="sm"
                  className="h-7"
                  disabled={setActive.isPending}
                  onClick={() => setActive.mutate({ id: p.id, active: true })}
                >
                  Reactivate
                </Button>
              )}
              <Button
                variant="outline"
                size="sm"
                className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                disabled={deletePlan.isPending}
                onClick={() => setDeletingPlan(p)}
              >
                Delete
              </Button>
            </>
          )}
        </span>
      ),
    });
    return cols;
  }, [canProcess, componentById, openEdit, setActive, deletePlan]);

  const allocationColumns = useMemo<Column<EmployeeFbpAllocationDTO>[]>(() => {
    const cols: Column<EmployeeFbpAllocationDTO>[] = [
      {
        key: "employee",
        header: "Employee",
        render: (a) => (
          <span className="font-medium">{employeeLabelById.get(a.employeeId) ?? a.employeeId}</span>
        ),
      },
      {
        key: "component",
        header: "Head",
        render: (a) => componentLabelFor(a),
      },
      {
        key: "monthlyAmount",
        header: "Monthly amount",
        render: (a) => <span className="font-medium tabular-nums">{inr(a.monthlyAmount)}</span>,
      },
      {
        key: "financialYear",
        header: "FY",
        render: (a) => <span className="text-muted-foreground">{a.financialYear}</span>,
      },
      {
        key: "updatedAt",
        header: "Updated",
        render: (a) => (
          <span className="text-muted-foreground">{a.updatedAt ? fmtDate(a.updatedAt.slice(0, 10)) : "—"}</span>
        ),
      },
    ];
    if (canProcess) {
      cols.push({
        key: "actions",
        header: "",
        className: "w-36 text-right",
        render: (a) => (
          <span className="inline-flex gap-2">
            <Button variant="outline" size="sm" className="h-7" onClick={() => openEditAllocation(a)}>
              Edit
            </Button>
            <Button
              variant="outline"
              size="sm"
              className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
              disabled={deleteAllocation.isPending}
              onClick={() => setDeletingAlloc(a)}
            >
              Delete
            </Button>
          </span>
        ),
      });
    }
    return cols;
  }, [canProcess, componentLabelFor, deleteAllocation, employeeLabelById, openEditAllocation]);

  return (
    <div className="space-y-6">
      <div className="space-y-4">
        <div className="flex items-center justify-between gap-2">
          <p className="text-sm text-muted-foreground">
            Flexible benefit plans define the heads employees can choose monthly amounts for. Saving a
            choice here validates it against the head limits, exactly like the employee self-service write.
          </p>
          {canProcess && (
            <Button onClick={openCreate}>
              <Plus className="mr-1.5 h-4 w-4" /> New FBP plan
            </Button>
          )}
        </div>

        <DataTable
          columns={planColumns}
          rows={plans}
          loading={plansQ.isLoading}
          error={plansQ.isError}
          onRetry={handleRetryPlans}
          rowKey={planRowKey}
          compact
          emptyTitle="No FBP plans yet"
          emptyDescription={
            canProcess
              ? "Create the first plan and add its benefit heads (salary components)."
              : "FBP plans appear once payroll processing creates them."
          }
        />
      </div>

      <div className="space-y-4 border-t pt-4">
        <div>
          <h3 className="text-sm font-semibold">Employee allocations</h3>
          <p className="mt-1 text-sm text-muted-foreground">
            Monthly choices per employee and head. Deactivating a plan blocks new allocations until it is
            reactivated.
          </p>
        </div>

        <div className="flex flex-wrap items-end gap-3">
          <div className="space-y-1.5">
            <p className="text-xs font-medium text-muted-foreground">Plan</p>
            <Select value={allocPlanId} onValueChange={setAllocPlanId}>
              <SelectTrigger className="h-9 w-full min-w-56 bg-card" aria-label="Pick an FBP plan">
                <SelectValue placeholder="Pick a plan" />
              </SelectTrigger>
              <SelectContent>
                {plans.map((p) => (
                  <SelectItem key={p.id} value={p.id}>
                    {p.name}{isFbpPlanActive(p) ? "" : " (inactive)"}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <p className="text-xs font-medium text-muted-foreground">Employee</p>
            <Select value={allocEmployeeId} onValueChange={setAllocEmployeeId}>
              <SelectTrigger className="h-9 w-full min-w-64 bg-card" aria-label="Pick an employee">
                <SelectValue placeholder="Pick an employee" />
              </SelectTrigger>
              <SelectContent>
                {employees.map((e) => (
                  <SelectItem key={e.id} value={e.id}>
                    {e.name} ({e.employeeCode})
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <p className="text-xs font-medium text-muted-foreground">Financial year</p>
            <Input
              value={allocFy}
              onChange={(e) => setAllocFy(e.target.value)}
              placeholder="2026-27"
              className="h-9 w-28 bg-card"
              aria-label="Financial year"
            />
          </div>
          {canProcess && (
            <Button disabled={!allocPlanId || !allocEmployeeId} onClick={openNewAllocation}>
              <Plus className="mr-1.5 h-4 w-4" /> New allocation
            </Button>
          )}
        </div>

        {!allocPlanId || !allocEmployeeId ? (
          <EmptyState
            title="Pick a plan and an employee"
            description="Select an FBP plan and an employee to view or record their monthly choices."
          />
        ) : (
          <DataTable
            columns={allocationColumns}
            rows={allocations}
            loading={allocationsQ.isLoading}
            error={allocationsQ.isError}
            onRetry={handleRetryAllocations}
            rowKey={allocationRowKey}
            compact
            emptyTitle="No allocations yet"
            emptyDescription="This employee has not chosen amounts for this plan in the selected financial year."
          />
        )}
      </div>

      <div className="space-y-4 border-t pt-4">
        <div>
          <h3 className="text-sm font-semibold">FBP proof review</h3>
          <p className="mt-1 text-sm text-muted-foreground">
            Proofs employees submit for reimbursement heads. Approving releases the claimed amount
            (up to the claimed/allocation cap) as the exempt FBP amount; rejected proofs can be
            resubmitted by the employee.
          </p>
        </div>
        <div className="flex flex-wrap items-end gap-3">
          <div className="space-y-1.5">
            <p className="text-xs font-medium text-muted-foreground">Employee</p>
            <Select value={proofEmployeeId} onValueChange={setProofEmployeeId}>
              <SelectTrigger className="h-9 w-full min-w-64 bg-card" aria-label="Filter proofs by employee">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="all">All employees</SelectItem>
                {employees.map((e) => (
                  <SelectItem key={e.id} value={e.id}>
                    {e.name} ({e.employeeCode})
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <p className="text-xs font-medium text-muted-foreground">Status</p>
            <Select value={proofStatus} onValueChange={setProofStatus}>
              <SelectTrigger className="h-9 w-full min-w-44 bg-card" aria-label="Filter proofs by status">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="all">All statuses</SelectItem>
                {FBP_PROOF_STATUSES.map((s) => (
                  <SelectItem key={s} value={s}>{proofStatusLabel(s)}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <p className="text-xs font-medium text-muted-foreground">Financial year</p>
            <Input
              value={proofFy}
              onChange={(e) => setProofFy(e.target.value)}
              placeholder="All years"
              className="h-9 w-28 bg-card"
              aria-label="Filter proofs by financial year"
            />
          </div>
          {proofFiltersActive && (
            <Button type="button" variant="ghost" size="sm" onClick={clearProofFilters}>
              Clear filters
            </Button>
          )}
        </div>
        <FbpProofReviewSection
          proofs={proofQueue.proofs}
          loading={proofQueue.isLoading}
          error={proofQueue.isError}
          onRetry={proofQueue.refetch}
          canProcess={canProcess}
          submitting={proofQueue.reviewing}
          onReview={(input) => proofQueue.review(input)}
          employeeLabel={(id) => employeeLabelById.get(id)}
        />
      </div>

      <FbpPlanDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        editing={editingPlan}
        components={components}
        componentsLoading={componentsQ.isLoading}
        loading={createPlan.isPending || updatePlan.isPending}
        onSave={(form) =>
          editingPlan
            ? updatePlan.mutate({ id: editingPlan.id, form })
            : createPlan.mutate(form)
        }
      />

      <FbpAllocationDialog
        open={allocDialogOpen}
        onOpenChange={setAllocDialogOpen}
        plan={selectedPlan}
        employees={employees}
        initial={editingAlloc}
        defaultEmployeeId={allocEmployeeId}
        defaultFinancialYear={allocFy.trim() || currentFinancialYear()}
        componentLabelFor={componentLabelFor}
        loading={upsertAllocation.isPending}
        onSave={(form) => upsertAllocation.mutate(form)}
      />

      <ConfirmDialog
        open={deletingPlan !== null}
        onOpenChange={(open) => {
          if (!open) setDeletingPlan(null);
        }}
        title="Delete this FBP plan?"
        description={
          deletingPlan
            ? `Delete "${deletingPlan.name}"? Its heads are removed with it. This cannot be undone.`
            : ""
        }
        confirmLabel="Delete plan"
        destructive
        onConfirm={() => {
          if (deletingPlan) deletePlan.mutate(deletingPlan.id);
        }}
      />

      <ConfirmDialog
        open={deletingAlloc !== null}
        onOpenChange={(open) => {
          if (!open) setDeletingAlloc(null);
        }}
        title="Delete this allocation?"
        description={
          deletingAlloc
            ? `Delete the ${inr(deletingAlloc.monthlyAmount)} monthly allocation for ${componentLabelFor(deletingAlloc)} (FY ${deletingAlloc.financialYear})? This cannot be undone.`
            : ""
        }
        confirmLabel="Delete allocation"
        destructive
        onConfirm={() => {
          if (deletingAlloc) deleteAllocation.mutate(deletingAlloc.id);
        }}
      />
    </div>
  );
}

function FbpPlanDialog({
  open,
  onOpenChange,
  editing,
  components,
  componentsLoading,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  editing: FbpPlanDTO | null;
  components: SalaryComponentDTO[];
  componentsLoading: boolean;
  loading: boolean;
  onSave: (form: PlanForm) => void;
}) {
  const [form, setForm] = useState<PlanForm>({ name: "", description: "", heads: [blankHead()] });

  // Reset on open (guarded render-phase re-seed, PayGroupsTab pattern).
  const seedKey = open ? editing?.id ?? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm(
        editing
          ? {
              name: editing.name,
              description: editing.description ?? "",
              heads:
                editing.components.length > 0
                  ? editing.components.map((h) => ({
                      componentId: h.componentId,
                      monthlyLimit: h.monthlyLimit != null ? String(h.monthlyLimit) : "",
                      restrictOverride: h.restrictOverride === true,
                    }))
                  : [blankHead()],
            }
          : { name: "", description: "", heads: [blankHead()] },
      );
    }
  }

  const takenIds = new Set(form.heads.map((h) => h.componentId).filter(Boolean));
  const headsValid = form.heads.every((h) => {
    if (!h.componentId) return false;
    if (h.monthlyLimit.trim() !== "") {
      const limit = Number(h.monthlyLimit);
      if (!Number.isFinite(limit) || limit < 0) return false;
      if (h.restrictOverride && !(limit > 0)) return false;
    } else if (h.restrictOverride) {
      return false;
    }
    return true;
  });
  const valid = form.name.trim().length > 0 && headsValid && components.length > 0;

  const updateHead = (index: number, patch: Partial<HeadForm>) =>
    setForm((prev) => ({
      ...prev,
      heads: prev.heads.map((h, i) => (i === index ? { ...h, ...patch } : h)),
    }));

  const updateLimit = (index: number, value: string) =>
    setForm((prev) => ({
      ...prev,
      heads: prev.heads.map((h, i) =>
        i === index
          ? {
              ...h,
              monthlyLimit: value,
              // Restrict-override needs a positive limit to be meaningful.
              restrictOverride: Number(value) > 0 ? h.restrictOverride : false,
            }
          : h,
      ),
    }));

  const removeHead = (index: number) =>
    setForm((prev) => ({
      ...prev,
      heads: prev.heads.length <= 1 ? [blankHead()] : prev.heads.filter((_, i) => i !== index),
    }));

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{editing ? "Edit FBP plan" : "New FBP plan"}</DialogTitle>
          <DialogDescription>
            Heads are the salary components employees can choose monthly amounts for. Leave a head&apos;s
            monthly limit blank for an uncapped head.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="fbp-plan-name">Name</Label>
            <Input
              id="fbp-plan-name"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              placeholder="e.g. Flexi benefits 2026-27"
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="fbp-plan-description">Description</Label>
            <Input
              id="fbp-plan-description"
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              placeholder="Optional — what this plan covers"
            />
          </div>

          <div className="space-y-2">
            <div className="flex items-end justify-between gap-2">
              <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                Benefit heads
              </p>
              <Button
                type="button"
                variant="outline"
                size="sm"
                className="h-7"
                disabled={components.length === 0}
                onClick={() => setForm((prev) => ({ ...prev, heads: [...prev.heads, blankHead()] }))}
              >
                <Plus className="mr-1 h-3.5 w-3.5" /> Add head
              </Button>
            </div>
            {componentsLoading ? (
              <p className="text-sm text-muted-foreground">Loading salary components…</p>
            ) : components.length === 0 ? (
              <p className="text-sm text-muted-foreground">
                No salary components yet — create components before defining plan heads.
              </p>
            ) : (
              <>
                <div className="grid grid-cols-[1fr_9rem_8rem_2rem] items-end gap-2">
                  <p className="text-xs text-muted-foreground">Component</p>
                  <p className="text-xs text-muted-foreground">Monthly limit (₹)</p>
                  <p className="text-xs text-muted-foreground">Restrict override</p>
                  <span />
                </div>
                {form.heads.map((head, i) => {
                  const canRestrict = Number(head.monthlyLimit) > 0;
                  return (
                    <div key={i} className="grid grid-cols-[1fr_9rem_8rem_2rem] items-start gap-2">
                      <Select
                        value={head.componentId}
                        onValueChange={(v) => updateHead(i, { componentId: v })}
                      >
                        <SelectTrigger
                          className="w-full"
                          aria-label={`Head ${i + 1} component`}
                        >
                          <SelectValue placeholder="Pick a component" />
                        </SelectTrigger>
                        <SelectContent>
                          {components
                            .filter((c) => c.id === head.componentId || !takenIds.has(c.id))
                            .map((c) => (
                              <SelectItem key={c.id} value={c.id}>
                                {salaryComponentLabel(c)}
                              </SelectItem>
                            ))}
                        </SelectContent>
                      </Select>
                      <Input
                        type="number"
                        min={0}
                        value={head.monthlyLimit}
                        onChange={(e) => updateLimit(i, e.target.value)}
                        placeholder="Uncapped"
                        aria-label={`Head ${i + 1} monthly limit`}
                      />
                      <div className="pt-1">
                        <label className="flex items-center gap-1.5 text-xs font-medium">
                          <input
                            type="checkbox"
                            checked={head.restrictOverride}
                            disabled={!canRestrict}
                            onChange={(e) => updateHead(i, { restrictOverride: e.target.checked })}
                            aria-label={`Head ${i + 1} restrict override`}
                          />
                          All-or-nothing
                        </label>
                        {!canRestrict && (
                          <p className="mt-1 text-[11px] text-muted-foreground">
                            Needs a positive limit — then employees may choose only 0 or the full limit.
                          </p>
                        )}
                      </div>
                      <Button
                        type="button"
                        variant="ghost"
                        size="icon"
                        className="h-9 w-9 text-muted-foreground"
                        aria-label={`Remove head ${i + 1}`}
                        onClick={() => removeHead(i)}
                      >
                        <Trash2 className="h-4 w-4" />
                      </Button>
                    </div>
                  );
                })}
              </>
            )}
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSave(form)}>
            {editing ? "Save changes" : "Create plan"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function FbpAllocationDialog({
  open,
  onOpenChange,
  plan,
  employees,
  initial,
  defaultEmployeeId,
  defaultFinancialYear,
  componentLabelFor,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  plan: FbpPlanDTO | null;
  employees: EmployeeOptionDTO[];
  initial: EmployeeFbpAllocationDTO | null;
  defaultEmployeeId: string;
  defaultFinancialYear: string;
  componentLabelFor: (a: EmployeeFbpAllocationDTO) => string;
  loading: boolean;
  onSave: (form: AllocationForm) => void;
}) {
  const [form, setForm] = useState<AllocationForm>({
    employeeId: "",
    componentId: "",
    amount: "",
    financialYear: defaultFinancialYear,
  });

  // Reset on open (guarded render-phase re-seed).
  const seedKey = open ? initial?.id ?? `new-${defaultEmployeeId}` : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm(
        initial
          ? {
              employeeId: initial.employeeId,
              componentId: initial.componentId,
              amount: initial.monthlyAmount != null ? String(initial.monthlyAmount) : "",
              financialYear: initial.financialYear,
            }
          : {
              employeeId: defaultEmployeeId,
              componentId: "",
              amount: "",
              financialYear: defaultFinancialYear,
            },
      );
    }
  }

  const heads = plan?.components ?? [];
  const head = heads.find((h) => h.componentId === form.componentId) ?? null;
  const amount = Number(form.amount);
  const amountMissing = form.amount.trim() === "";
  const warning =
    head && !amountMissing
      ? fbpAmountWarning(
          head,
          amount,
          head.componentKey ?? form.componentId,
        )
      : null;

  const valid =
    !!form.employeeId &&
    !!form.componentId &&
    !!plan &&
    !amountMissing &&
    Number.isFinite(amount) &&
    amount >= 0 &&
    form.financialYear.trim().length > 0;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{initial ? "Edit allocation" : "New allocation"}</DialogTitle>
          <DialogDescription>
            {plan
              ? `One employee's monthly choice for a head of "${plan.name}".`
              : "Pick a plan and an employee first."}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label id="fbp-alloc-employee-label">Employee</Label>
            <Select
              value={form.employeeId}
              onValueChange={(v) => setForm({ ...form, employeeId: v })}
            >
              <SelectTrigger id="fbp-alloc-employee" aria-labelledby="fbp-alloc-employee-label" className="w-full">
                <SelectValue placeholder="Pick an employee" />
              </SelectTrigger>
              <SelectContent>
                {employees.map((e) => (
                  <SelectItem key={e.id} value={e.id}>
                    {e.name} ({e.employeeCode})
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label id="fbp-alloc-component-label">Head (component)</Label>
            <Select
              value={form.componentId}
              onValueChange={(v) => setForm({ ...form, componentId: v })}
            >
              <SelectTrigger id="fbp-alloc-component" aria-labelledby="fbp-alloc-component-label" className="w-full">
                <SelectValue placeholder="Pick a plan head" />
              </SelectTrigger>
              <SelectContent>
                {heads.map((h) => (
                  <SelectItem key={h.id} value={h.componentId}>
                    {h.componentKey ?? h.componentId}
                    {h.monthlyLimit != null ? ` · max ${inr(h.monthlyLimit)}/mo` : " · uncapped"}
                    {h.restrictOverride === true ? " · all-or-nothing" : ""}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {head?.monthlyLimit != null && (
              <p className="text-xs text-muted-foreground">
                Monthly limit {inr(head.monthlyLimit)}
                {head.restrictOverride === true
                  ? " — restrict-override head: only 0 or the full limit is allowed."
                  : "."}
              </p>
            )}
            {initial && (
              <p className="text-xs text-muted-foreground">
                Currently: {componentLabelFor(initial)} · {inr(initial.monthlyAmount)}/mo.
              </p>
            )}
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="fbp-alloc-amount">Monthly amount (₹)</Label>
              <Input
                id="fbp-alloc-amount"
                type="number"
                min={0}
                value={form.amount}
                onChange={(e) => setForm({ ...form, amount: e.target.value })}
                placeholder="0"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="fbp-alloc-fy">Financial year</Label>
              <Input
                id="fbp-alloc-fy"
                value={form.financialYear}
                onChange={(e) => setForm({ ...form, financialYear: e.target.value })}
                placeholder="2026-27"
              />
            </div>
          </div>
          {warning && <p className="text-xs text-warning dark:text-warning">{warning}</p>}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSave(form)}>
            Save allocation
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
