"use client";

// ESS — my FBP (flexible benefit plan) allocations card.
// Contract = backend slice R2 (`FbpController` ESS pair):
//   GET  /api/v1/tenant/payroll/fbp-allocations/me?planId=&financialYear= -> bare array of
//        EmployeeFbpAllocationResponse rows (own choices across plans; no plan
//        names or head limits are carried on this shape)
//   POST /api/v1/tenant/payroll/fbp-allocations/me  {planId,componentId,monthlyAmount,financialYear}
//        (upsert; the employee always comes from the session)
//
// The HR plan catalog (GET /fbp-plans) requires payroll:read_all server-side
// and is NOT open to plain ESS users. Slice F14 consumes the session-scoped
// U1 catalog (`GET /fbp-allocations/me/catalog`, see `./useFbpCatalog`):
// plan/head options with category/limits/restrict flags for the signed-in
// employee, so a NEW employee with zero allocations can make a first
// choice. The catalog is optional enrichment — when it is unavailable
// (fetch failure, e.g. unlinked session) the plan list falls back
// to the employee's own allocation rows, exactly the pre-F14 behaviour,
// and payroll validates amounts against the plan limits on save (400s
// surface verbatim via toast). When the signed-in user also holds
// payroll:read_all (e.g. payroll staff viewing ESS), the HR catalog is
// fetched too and wins over the session catalog for the same plan.
//
// Slice F11 adds the proof row under reimbursement heads (known category,
// proof-status fields on the allocation DTO, or an own-proofs list row):
// claimed amount + submit/resubmit against the landed T1
// `POST /fbp-proofs/me`, status + reviewer note from
// `GET /fbp-proofs/me` (see FbpProofs.tsx header).

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { currentFinancialYear } from "@/modules/payroll/calculators/financial-year";
import type { EmployeeFbpAllocationDTO, FbpPlanComponentDTO } from "@/modules/payroll/types";
import {
  FBP_PLANS_QUERY_KEY, fbpAmountWarning, loadFbpPlans, normalizeFbpList,
} from "@/modules/payroll/ui/fbp-helpers";
import {
  ESS_FBP_PROOFS_QUERY_KEY, FBP_PROOF_ME_LIST_PATH, FBP_PROOF_SUBMIT_PATH, FBP_PROOFS_LIVE,
  FbpProofStatusBadge, isReimbursementHead, normalizeFbpProofList, readAllocationProof,
} from "@/modules/payroll/ui/fbp-proofs-shared";
import type { FbpProofDTO } from "@/modules/payroll/types";
import { useEssFbpCatalog } from "./useFbpCatalog";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";
import { inr } from "@/shared/utils/format";

interface EssFbpHead {
  componentId: string;
  label: string;
  monthlyLimit: number | null;
  restrictOverride: boolean;
  /** Salary-component category when known (catalog or allocation DTO);
   *  REIMBURSEMENT heads carry the F11 proof requirement. */
  category: string | null;
  /** True when the plan catalog supplied this head's limit/flag. */
  limitKnown: boolean;
}

/** Structural subset shared by the HR plan head (`FbpPlanComponentDTO`,
 *  no display label — key only) and the session catalog head
 *  (`FbpCatalogHeadDTO`, slice U1 — carries the component's display
 *  `label`, preferred over the key when present). */
function headFromCatalog(
  head: Pick<FbpPlanComponentDTO, "componentId" | "componentKey" | "category" | "monthlyLimit" | "restrictOverride"> & {
    label?: string | null;
  },
): EssFbpHead {
  return {
    componentId: head.componentId,
    label: head.label ?? head.componentKey ?? head.componentId,
    monthlyLimit: head.monthlyLimit,
    restrictOverride: head.restrictOverride === true,
    category: head.category ?? null,
    limitKnown: true,
  };
}

export function FbpCard({ employeeId, employeeIdKnown = true }: { employeeId: string | null; employeeIdKnown?: boolean }) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canReadPlans = hasPerm(permissions, "payroll:read_all");
  const financialYear = currentFinancialYear();
  const [selectedPlanId, setSelectedPlanId] = useState("");
  const [pendingPlanId, setPendingPlanId] = useState<string | null>(null);
  const [hasUnsavedEdits, setHasUnsavedEdits] = useState(false);

  const allocationsQ = useQuery({
    queryKey: ["ess", "fbp-allocations", financialYear],
    queryFn: async () =>
      normalizeFbpList<EmployeeFbpAllocationDTO>(
        await api.get<unknown>(
          `/api/v1/tenant/payroll/fbp-allocations/me?financialYear=${encodeURIComponent(financialYear)}`,
        ),
      ),
    enabled: !!employeeId,
  });
  const allocations = useMemo(() => allocationsQ.data ?? [], [allocationsQ.data]);

  // F11: own proof rows (status source per head) from the landed T1
  // `GET /fbp-proofs/me?financialYear=`; allocation-carried proof
  // fields / reimbursement category remain as fallbacks.
  const proofsQ = useQuery({
    queryKey: [...ESS_FBP_PROOFS_QUERY_KEY, financialYear],
    queryFn: async () =>
      normalizeFbpProofList(
        await api.get<unknown>(
          `${FBP_PROOF_ME_LIST_PATH}?financialYear=${encodeURIComponent(financialYear)}`,
        ),
      ),
    enabled: FBP_PROOFS_LIVE && !!employeeId,
  });
  const listedProofByComponent = useMemo(() => {
    const map = new Map<string, FbpProofDTO>();
    for (const p of proofsQ.data ?? []) {
      if (!p.componentId) continue;
      if (p.financialYear && p.financialYear !== financialYear) continue;
      map.set(p.componentId, p);
    }
    return map;
  }, [proofsQ.data, financialYear]);

  // Proof rows carry the head category (enriched server-side) — a
  // category source for plain ESS users alongside the session catalog
  // (F14/U1) when available; the HR catalog and the salary-component
  // list both need payroll:read_all.
  const proofCategoryByComponent = useMemo(() => {
    const map = new Map<string, string>();
    for (const p of listedProofByComponent.values()) {
      if (p.componentId && p.category) map.set(p.componentId, p.category);
    }
    return map;
  }, [listedProofByComponent]);

  // Optional catalog: only fetched for users who already hold
  // payroll:read_all (the endpoint 403s otherwise). Its failure never blocks
  // the card — plan options then come from the employee's own rows alone.
  const plansQ = useQuery({
    queryKey: FBP_PLANS_QUERY_KEY,
    queryFn: loadFbpPlans,
    enabled: canReadPlans && !!employeeId,
  });

  // F14: session-scoped catalog (U1) — fetched for every ESS user, not
  // gated on payroll:read_all. Optional enrichment ONLY: a failed fetch
  // (unlinked session 400, network, ...) leaves `catalogQ.data`
  // undefined and the card behaves exactly as before F14 — plans/heads
  // derived from the employee's own rows, server validating on save.
  // No error UI on this query by design (see useFbpCatalog header).
  const catalogQ = useEssFbpCatalog(!!employeeId);
  const catalogPlans = useMemo(() => catalogQ.data ?? [], [catalogQ.data]);

  // Head category known from ANY catalog plan (feeds derived heads whose
  // plan definition is otherwise unknown — proof scoping below).
  const catalogCategoryByComponent = useMemo(() => {
    const map = new Map<string, string>();
    for (const plan of catalogPlans) {
      for (const h of plan.heads) {
        if (h.category) map.set(h.componentId, h.category);
      }
    }
    return map;
  }, [catalogPlans]);

  const planOptions = useMemo(() => {
    const labels = new Map<string, string>();
    for (const plan of plansQ.data ?? []) {
      if (plan.isActive !== false) labels.set(plan.id, plan.name);
    }
    // Session catalog fills plans the HR fetch (permission-gated) and the
    // employee's own rows cannot supply — notably for a new employee with
    // zero allocations. Existing labels (HR) keep priority. The catalog
    // only carries ACTIVE plans (server-side), so no active check here.
    for (const plan of catalogPlans) {
      if (!labels.has(plan.planId)) labels.set(plan.planId, plan.planName);
    }
    for (const a of allocations) {
      if (!labels.has(a.planId)) labels.set(a.planId, `FBP plan ${a.planId.slice(0, 8)}`);
    }
    return [...labels.entries()].map(([id, label]) => ({ id, label }));
  }, [plansQ.data, catalogPlans, allocations]);

  const planId =
    selectedPlanId && planOptions.some((o) => o.id === selectedPlanId)
      ? selectedPlanId
      : planOptions[0]?.id ?? "";

  const knownPlan = (plansQ.data ?? []).find((p) => p.id === planId) ?? null;
  // Session-catalog definition for the selected plan (F14/U1); the HR
  // catalog above wins when both are available (same heads, richer DTO).
  const knownCatalogPlan = catalogPlans.find((p) => p.planId === planId) ?? null;

  const planAllocations = useMemo(
    () => allocations.filter((a) => a.planId === planId),
    [allocations, planId],
  );
  const allocationByComponent = useMemo(() => {
    const map = new Map<string, EmployeeFbpAllocationDTO>();
    for (const a of planAllocations) map.set(a.componentId, a);
    return map;
  }, [planAllocations]);

  const heads = useMemo<EssFbpHead[]>(() => {
    // Richest known definition first: HR catalog, then the session
    // catalog (F14/U1 — what lets a zero-allocation employee choose),
    // then heads derived from the employee's own rows alone.
    const base: EssFbpHead[] = (
      knownPlan
        ? knownPlan.components.map(headFromCatalog)
        : knownCatalogPlan
          ? knownCatalogPlan.heads.map(headFromCatalog)
          : []
    ).map((h) =>
      // Category enrichment (F17): a head whose own source left category
      // null (HR catalog enrichment for a deleted component, say) still
      // scopes its proof row when the session catalog or an own-proof
      // row knows the category — known category => REIMBURSEMENT only.
      h.category != null
        ? h
        : {
            ...h,
            category:
              proofCategoryByComponent.get(h.componentId) ??
              catalogCategoryByComponent.get(h.componentId) ??
              null,
          },
    );
    const seen = new Set(base.map((h) => h.componentId));
    // Union: an already-saved allocation head missing from the known
    // plan definition (head removed from the plan, catalog scoped to
    // new choices) must stay visible/editable rather than vanish.
    for (const a of planAllocations) {
      if (seen.has(a.componentId)) continue;
      seen.add(a.componentId);
      base.push({
        componentId: a.componentId,
        label:
          listedProofByComponent.get(a.componentId)?.componentKey ??
          `Component ${a.componentId.slice(0, 8)}`,
        monthlyLimit: null,
        restrictOverride: false,
        // Category precedence: allocation DTO, then own-proof enrichment,
        // then the session catalog (any plan carrying this head).
        category:
          a.category ??
          proofCategoryByComponent.get(a.componentId) ??
          catalogCategoryByComponent.get(a.componentId) ??
          null,
        limitKnown: false,
      });
    }
    return base;
  }, [
    knownPlan, knownCatalogPlan, planAllocations,
    listedProofByComponent, proofCategoryByComponent, catalogCategoryByComponent,
  ]);

  const savedSignature = heads
    .map((h) => `${h.componentId}=${allocationByComponent.get(h.componentId)?.monthlyAmount ?? ""}`)
    .join("|");

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-3">
        <CardTitle className="text-sm font-medium">My FBP allocations</CardTitle>
        <p className="mt-1 text-xs text-muted-foreground">
          FY {financialYear} · choose the monthly amount for each flexible benefit head. Amounts are validated
          against the plan limits when you save.
        </p>
      </CardHeader>
      <CardContent className="space-y-4">
        {employeeId && proofsQ.isError && (
          <InlineErrorMessage
            message={proofsQ.error instanceof Error ? proofsQ.error.message : "Could not load your proofs."}
            error={proofsQ.error} onRetry={() => void proofsQ.refetch()}
          />
        )}
        {!employeeId ? (
          employeeIdKnown ? (
            <p className="text-sm text-muted-foreground">
              Your FBP choices appear here once your account is linked to an employee profile.
            </p>
          ) : (
            <Skeleton className="h-24 w-full" />
          )
        ) : allocationsQ.isLoading ||
          (planOptions.length === 0 &&
            // Wait for the session catalog too: with zero allocations the
            // catalog may be the only source of plan options (F14/U1) —
            // flashing "no plans yet" before it resolves would mislead.
            (catalogQ.isLoading || (canReadPlans && plansQ.isLoading))) ? (
          <Skeleton className="h-24 w-full" />
        ) : allocationsQ.isError ? (
          <InlineErrorMessage
            message={
              allocationsQ.error instanceof ApiClientError
                ? allocationsQ.error.message
                : "Could not load your FBP allocations."
            }
            onRetry={() => void allocationsQ.refetch()}
          />
        ) : planOptions.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            No flexible benefit plan choices yet. When HR opens an FBP plan for you, your heads and amounts
            will appear here.
          </p>
        ) : (
          <>
            <div className="space-y-1.5">
              <Label id="ess-fbp-plan-label" className="text-xs text-muted-foreground">Plan</Label>
              <Select
                value={planId}
                onValueChange={(nextPlan) => {
                  if (nextPlan === planId) return;
                  if (hasUnsavedEdits) {
                    setPendingPlanId(nextPlan);
                    return;
                  }
                  setSelectedPlanId(nextPlan);
                }}
              >
                <SelectTrigger
                  id="ess-fbp-plan"
                  aria-labelledby="ess-fbp-plan-label"
                  className="w-full sm:w-72"
                >
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {planOptions.map((o) => (
                    <SelectItem key={o.id} value={o.id}>{o.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            {heads.length === 0 ? (
              <p className="text-sm text-muted-foreground">
                This plan has no benefit heads configured yet.
              </p>
            ) : (
              <FbpHeadsEditor
                key={`${planId}:${savedSignature}`}
                planId={planId}
                financialYear={financialYear}
                heads={heads}
                allocationByComponent={allocationByComponent}
                listedProofByComponent={listedProofByComponent}
                proofsUnavailable={proofsQ.isError}
                onDirtyChange={setHasUnsavedEdits}
                onSaved={() => {
                  void qc.invalidateQueries({ queryKey: ["ess", "fbp-allocations"] });
                }}
              />
            )}
          </>
        )}
      </CardContent>
      <ConfirmDialog
        open={pendingPlanId !== null}
        onOpenChange={(open) => !open && setPendingPlanId(null)}
        title="Discard unsaved FBP changes?"
        description="You have unsaved monthly amount edits for this benefit plan. Switching plans will discard them."
        confirmLabel="Switch plan"
        destructive
        onConfirm={() => {
          if (pendingPlanId) {
            setSelectedPlanId(pendingPlanId);
            setHasUnsavedEdits(false);
            setPendingPlanId(null);
          }
        }}
      />
    </Card>
  );
}

function FbpHeadsEditor({
  planId,
  financialYear,
  heads,
  allocationByComponent,
  listedProofByComponent,
  proofsUnavailable = false,
  onDirtyChange,
  onSaved,
}: {
  planId: string;
  financialYear: string;
  heads: EssFbpHead[];
  allocationByComponent: Map<string, EmployeeFbpAllocationDTO>;
  listedProofByComponent: Map<string, FbpProofDTO>;
  proofsUnavailable?: boolean;
  onDirtyChange?: (dirty: boolean) => void;
  onSaved: () => void;
}) {
  // Seeded from the saved rows; the parent remounts this editor (key change)
  // after a save so the inputs re-seed from the server truth.
  const [amounts, setAmounts] = useState<Record<string, string>>(() =>
    Object.fromEntries(
      heads.map((h) => {
        const saved = allocationByComponent.get(h.componentId)?.monthlyAmount;
        return [h.componentId, saved != null ? String(saved) : ""];
      }),
    ),
  );

  function computeDirty(nextAmounts: Record<string, string>, ignoreComponentId?: string) {
    return heads.some((h) => {
      if (h.componentId === ignoreComponentId) return false;
      const saved = allocationByComponent.get(h.componentId)?.monthlyAmount;
      const initial = saved != null ? String(saved) : "";
      return (nextAmounts[h.componentId] ?? "") !== initial;
    });
  }

  function updateAmount(componentId: string, nextValue: string) {
    const next = { ...amounts, [componentId]: nextValue };
    setAmounts(next);
    onDirtyChange?.(computeDirty(next));
  }

  const saveMutation = useMutation({
    mutationFn: ({ componentId, monthlyAmount }: { componentId: string; monthlyAmount: number }) =>
      api.post("/api/v1/tenant/payroll/fbp-allocations/me", {
        planId,
        componentId,
        monthlyAmount,
        financialYear,
      }),
    onSuccess: (_data, vars) => {
      toast.success("FBP choice saved.");
      onDirtyChange?.(computeDirty(amounts, vars.componentId));
      onSaved();
    },
    // Server 400s (over limit, restrict-override, inactive plan) verbatim.
    onError: (e: Error) => toast.error(e.message),
  });

  const totalEffective = heads.reduce((sum, h) => {
    const n = Number(amounts[h.componentId]);
    if (!Number.isFinite(n) || n <= 0) return sum;
    return sum + (h.limitKnown && h.monthlyLimit != null ? Math.min(n, h.monthlyLimit) : n);
  }, 0);
  const anyLimitUnknown = heads.some((h) => !h.limitKnown);

  return (
    <div className="space-y-3">
      {saveMutation.isError && (
        <p
          role="alert"
          className="rounded-md border border-danger/30 bg-danger/10 px-3 py-2 text-xs text-danger"
        >
          {saveMutation.error instanceof Error
            ? saveMutation.error.message
            : "Could not save your FBP choice."}
        </p>
      )}
      {heads.map((head) => {
        const raw = amounts[head.componentId] ?? "";
        const num = Number(raw);
        const saved = allocationByComponent.get(head.componentId)?.monthlyAmount ?? null;
        const dirty = saved === null || !Number.isFinite(num) || num !== saved;
        const entered = raw.trim() !== "" && Number.isFinite(num);
        const warning =
          head.limitKnown && entered
            ? fbpAmountWarning(
                { monthlyLimit: head.monthlyLimit, restrictOverride: head.restrictOverride },
                num,
                head.label,
              )
            : null;
        const canSave =
          entered && num >= 0 && dirty && !saveMutation.isPending;
        const savingThis =
          saveMutation.isPending && saveMutation.variables?.componentId === head.componentId;
        const inputId = `ess-fbp-amount-${head.componentId}`;
        const allocation = allocationByComponent.get(head.componentId) ?? null;
        // F11 proof requirement: proof fields on the allocation DTO, or a
        // known REIMBURSEMENT head (catalog/allocation category). Without
        // either signal the head renders exactly as before (no proof UI).
        const listedProof = listedProofByComponent.get(head.componentId) ?? null;
        // Category unknown (session catalog fetch failed/unavailable and
        // allocations carry no category) — still
        // offer the proof row (pre-F14 fallback); the server validates
        // plan-head membership on submit. When the category IS known
        // (session/HR catalog head, allocation DTO, or own-proof
        // enrichment), only REIMBURSEMENT heads get proof UI (plus heads
        // that already carry a proof/signal, which implies reimburse).
        const categoryKnown = head.category != null || allocation?.category != null;
        const proofRequired =
          !!listedProof ||
          (allocation ? readAllocationProof(allocation).hasProofSignal : false) ||
          isReimbursementHead(head.category) ||
          isReimbursementHead(allocation?.category) ||
          !categoryKnown;
        return (
          <div key={head.componentId} className="border-t pt-3 first:border-t-0 first:pt-0">
          <div className="grid items-start gap-2 sm:grid-cols-[1fr_10rem_auto]">
            <div className="min-w-0">
              <Label htmlFor={inputId} className="text-sm font-medium">{head.label}</Label>
              <p className="mt-0.5 text-xs text-muted-foreground">
                {head.limitKnown
                  ? head.monthlyLimit != null
                    ? `Max ${inr(head.monthlyLimit)}/month${head.restrictOverride ? " · only 0 or the full limit" : ""}`
                    : "No cap"
                  : "Payroll applies the plan limit when it validates your choice."}
              </p>
              {warning && (
                <p id={`${inputId}-warning`} aria-live="polite" className="mt-0.5 text-xs text-warning-foreground dark:text-warning">{warning}</p>
              )}
            </div>
            <Input
              id={inputId}
              type="number"
              min={0}
              value={raw}
              onChange={(e) => updateAmount(head.componentId, e.target.value)}
              placeholder="0"
              aria-label={`${head.label} monthly amount`}
              aria-describedby={warning ? `${inputId}-warning` : undefined}
              aria-invalid={warning ? true : undefined}
            />
            <Button
              size="sm"
              aria-label={`Save ${head.label}`}
              disabled={!canSave}
              onClick={() => saveMutation.mutate({ componentId: head.componentId, monthlyAmount: num })}
            >
              {savingThis ? "Saving…" : "Save"}
            </Button>
          </div>
          {proofRequired && !proofsUnavailable && (
            <EssFbpProofRow
              headLabel={head.label}
              allocation={allocation}
              listedProof={listedProof}
              categoryKnown={categoryKnown}
              planId={planId}
              componentId={head.componentId}
              financialYear={financialYear}
              enteredAmount={entered && num > 0 ? num : null}
            />
          )}
          </div>
        );
      })}
      <p className="border-t pt-3 text-sm">
        Monthly total: <span className="font-semibold tabular-nums">{inr(totalEffective)}</span>
        {anyLimitUnknown && (
          <span className="text-xs text-muted-foreground">
            {" "}— plan limits are checked by payroll on save.
          </span>
        )}
      </p>
    </div>
  );
}

/**
 * F11 proof row for one reimbursement head: claimed-amount input +
 * submit/resubmit against the landed T1 `POST /fbp-proofs/me`
 * (`FbpProofSubmitRequest {planId,componentId,claimedAmount,
 * financialYear}`; one row per head/FY server-side — PENDING edits in
 * place, REJECTED returns to PENDING, APPROVED refuses resubmit 409).
 * Status/note come from the own-proofs list, falling back to
 * allocation-carried proof fields.
 */
function EssFbpProofRow({
  headLabel,
  allocation,
  listedProof,
  categoryKnown,
  planId,
  componentId,
  financialYear,
  enteredAmount,
}: {
  headLabel: string;
  allocation: EmployeeFbpAllocationDTO | null;
  listedProof: FbpProofDTO | null;
  categoryKnown: boolean;
  planId: string;
  componentId: string;
  financialYear: string;
  enteredAmount: number | null;
}) {
  const qc = useQueryClient();
  const allocInfo = allocation ? readAllocationProof(allocation) : null;
  // Own-proofs list (when live) wins over allocation-carried fields.
  const info = listedProof
    ? {
        status: listedProof.status,
        claimedAmount: listedProof.claimedAmount,
        approvedAmount: listedProof.approvedAmount ?? null,
        reviewNote: listedProof.reviewNote ?? null,
      }
    : allocInfo;
  const status = info?.status ?? null;
  const allocated = allocation?.monthlyAmount ?? enteredAmount;

  const [claimedRaw, setClaimedRaw] = useState(() =>
    info?.claimedAmount != null ? String(info.claimedAmount) : "",
  );
  const claimed = Number(claimedRaw);
  const claimedEntered = claimedRaw.trim() !== "";
  const claimedValid = claimedEntered && Number.isFinite(claimed) && claimed > 0;
  const capWarning =
    claimedValid && allocated != null && allocated > 0 && claimed > allocated
      ? `Exceeds your allocated ${inr(allocated)}/month for ${headLabel} — payroll may cap approval at the allocation.`
      : null;

  const submitMutation = useMutation({
    mutationFn: (claimedAmount: number) =>
      api.post(FBP_PROOF_SUBMIT_PATH, {
        planId,
        componentId,
        financialYear,
        claimedAmount,
      }),
    onSuccess: () => {
      toast.success(status === "REJECTED" ? "Proof resubmitted." : "Proof submitted for review.");
      void qc.invalidateQueries({ queryKey: ESS_FBP_PROOFS_QUERY_KEY });
      void qc.invalidateQueries({ queryKey: ["ess", "fbp-allocations"] });
    },
    onError: (e: Error) => toast.error(e.message),
  });

  const submitting = submitMutation.isPending;
  const canSubmit = FBP_PROOFS_LIVE && claimedValid && !submitting;
  const inputId = `ess-fbp-proof-claimed-${componentId}`;
  const rejected = status === "REJECTED";
  const approved = status === "APPROVED";
  const pending = status === "PENDING";

  return (
    <div className="mt-2 space-y-2 rounded-md bg-muted/40 px-3 py-2.5">
      <div className="flex flex-wrap items-center gap-2">
        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          {headLabel} proof
        </p>
        {status ? (
          <FbpProofStatusBadge status={status} />
        ) : (
          <span className="rounded-full border px-2 py-0.5 text-2xs font-medium text-muted-foreground">
            {categoryKnown ? "Proof required" : "Expense proof"}
          </span>
        )}
        {approved && info?.approvedAmount != null && (
          <span className="text-xs tabular-nums text-muted-foreground">
            approved {inr(info.approvedAmount)}
          </span>
        )}
        {pending && info?.claimedAmount != null && (
          <span className="text-xs tabular-nums text-muted-foreground">
            claimed {inr(info.claimedAmount)} · awaiting payroll review
          </span>
        )}
      </div>

      {rejected && (
        <p id={`${inputId}-rejected`} className="text-xs text-danger">
          Rejected{info?.reviewNote ? `: ${info.reviewNote}` : ""} — correct the amount and
          resubmit your proof.
        </p>
      )}

      {!approved && !pending && (
        <div className="grid items-start gap-2 sm:grid-cols-[1fr_auto]">
          <div>
            <Label htmlFor={inputId} className="sr-only">
              Claimed amount for {headLabel} proof
            </Label>
            <Input
              id={inputId}
              type="number"
              min={0}
              value={claimedRaw}
              onChange={(e) => setClaimedRaw(e.target.value)}
              placeholder={allocated != null && allocated > 0 ? String(allocated) : "Claimed amount (₹)"}
              aria-label={`${headLabel} claimed amount`}
              aria-describedby={[capWarning ? `${inputId}-cap-warning` : null, rejected ? `${inputId}-rejected` : null].filter(Boolean).join(" ") || undefined}
              aria-invalid={capWarning ? true : undefined}
              className="h-9 bg-card"
            />
            {capWarning && (
              <p id={`${inputId}-cap-warning`} aria-live="polite" className="mt-1 text-xs text-warning-foreground dark:text-warning">{capWarning}</p>
            )}
          </div>
          <Button
            size="sm"
            disabled={!canSubmit}
            onClick={() => submitMutation.mutate(claimed)}
          >
            {submitting ? "Submitting…" : rejected ? "Resubmit proof" : "Submit proof"}
          </Button>
        </div>
      )}
    </div>
  );
}
