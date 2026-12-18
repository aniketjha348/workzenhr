"use client";

// Platform subscriptions — filter/search directory with per-subscription
// management (plan, status, cycle, seats) and manual renewal.
import { BASE_DOMAIN } from "@/config/base-domain";
import { useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { addMonths, format } from "date-fns";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate } from "@/shared/utils/format";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { PlanDTO, SubscriptionDTO } from "@/modules/billing/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ManageSubscriptionDialog, STATUS_OPTIONS } from "./ManageSubscriptionDialog";

const PAGE_SIZE = 15;

const EMPTY_SUBSCRIPTIONS: SubscriptionDTO[] = [];

function subscriptionRowKey(s: SubscriptionDTO) {
  return s.id;
}

function cycleLabel(value: string): string {
  return value === "MONTHLY" ? "Monthly" : value === "YEARLY" ? "Yearly" : value;
}

export default function SubscriptionsPage() {
  const queryClient = useQueryClient();
  const [searchInput, setSearchInput] = useState("");
  // Pattern A (deferred server search): the settled/deferred value drives
  // the query; the page reset below fires once per settled change (employees.tsx
  // precedent). No render-phase navigate — that would setState the Router
  // mid-render; the effect + ref guard preserves a cold-loaded ?page=.
  const deferredSearch = useDeferredValue(searchInput.trim());
  const prevDeferredSearchRef = useRef(deferredSearch);
  // URL-backed list state (defaults stripped from the URL): ?status=&page=
  const route = useRoute();
  const [status] = useUrlString("status", "ALL");
  const [pageParam, setPageUrl] = useUrlInt("page", 1);
  const page = Math.max(1, pageParam);
  const [manageId, setManageId] = useState<string | null>(null);
  const [renewId, setRenewId] = useState<string | null>(null);
  const [repriceId, setRepriceId] = useState<string | null>(null);

  // Filter change + page reset must land in ONE navigate: the per-key URL
  // setters close over the pre-change route.query, so calling setStatus and
  // setPageUrl in the same handler would clobber the first patch.
  const applyFilter = (patch: Record<string, string | undefined>) =>
    navigate(`${route.path}${buildQueryString(route.query, patch)}`);

  // Settled search change resets URL page=1 with replace, exactly once.
  useEffect(() => {
    if (prevDeferredSearchRef.current === deferredSearch) return;
    prevDeferredSearchRef.current = deferredSearch;
    setPageUrl(1, { replace: true });
  }, [deferredSearch, setPageUrl]);

  const params = new URLSearchParams({ page: String(page), pageSize: String(PAGE_SIZE) });
  if (deferredSearch) params.set("search", deferredSearch);
  if (status !== "ALL") params.set("status", status);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "subscriptions", { search: deferredSearch, status, page }],
    queryFn: ({ signal }) => api.get<ListResponse<SubscriptionDTO>>(`/api/v1/platform/subscriptions?${params.toString()}`, signal),
    placeholderData: keepPreviousData,
  });

  const { data: plansData } = useQuery({
    queryKey: ["platform", "plans"],
    queryFn: () => api.get<{ rows: PlanDTO[] }>("/api/v1/platform/plans"),
  });
  const planOptions = (plansData?.rows ?? []).filter((p) => p.isActive).map((p) => ({ value: p.key, label: p.name }));

  const renewMutation = useMutation({
    mutationFn: (id: string) =>
      api.post<{ subscription: SubscriptionDTO; payment: { invoiceNumber: string } }>(`/api/v1/platform/subscriptions/${id}/renew`),
    onSuccess: (res) => {
      toast.success(`Subscription renewed until ${fmtDate(res.subscription.currentPeriodEnd)} — invoice ${res.payment.invoiceNumber} recorded.`);
      queryClient.invalidateQueries({ queryKey: ["platform", "subscriptions"] });
      queryClient.invalidateQueries({ queryKey: ["platform", "dashboard"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const repriceMutation = useMutation({
    mutationFn: (id: string) =>
      api.post<{ snapshot: { planVersion: number } }>(`/api/v1/platform/subscriptions/${id}/reprice`),
    onSuccess: (res) => {
      toast.success(`Repriced — new entitlement snapshot at plan v${res.snapshot.planVersion}.`);
      queryClient.invalidateQueries({ queryKey: ["platform", "subscriptions"] });
      queryClient.invalidateQueries({ queryKey: ["platform", "subscription-snapshots"] });
      queryClient.invalidateQueries({ queryKey: ["platform", "dashboard"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? EMPTY_SUBSCRIPTIONS;
  const managed = manageId ? rows.find((r) => r.id === manageId) ?? null : null;
  const renewed = renewId ? rows.find((r) => r.id === renewId) ?? null : null;
  const repricing = repriceId ? rows.find((r) => r.id === repriceId) ?? null : null;

  // Primitive busy-flags for the columns memo: identity changes only when
  // the pending renew/reprice target changes. Setters are stable; including
  // them documents the capture without ever forcing a rebuild.
  const renewBusyId = renewMutation.isPending ? (renewMutation.variables ?? null) : null;
  const repriceBusyId = repriceMutation.isPending ? (repriceMutation.variables ?? null) : null;

  const columns = useMemo<Column<SubscriptionDTO>[]>(
    () => [
      {
        key: "tenant",
        header: "Organization",
        render: (s) => (
          <div className="min-w-0">
            <p className="truncate font-medium">{s.tenantName}</p>
            <p className="truncate text-xs text-muted-foreground">{s.tenantSlug}.{BASE_DOMAIN}</p>
          </div>
        ),
      },
      { key: "planName", header: "Plan", render: (s) => s.planName },
      { key: "billingCycle", header: "Billing", render: (s) => cycleLabel(s.billingCycle) },
      { key: "seats", header: "Seats", render: (s) => <span className="tabular-nums">{s.seats}</span>, className: "tabular-nums" },
      { key: "status", header: "Status", render: (s) => <StatusBadge value={s.status} /> },
      { key: "currentPeriodEnd", header: "Period ends", render: (s) => <span className="whitespace-nowrap">{fmtDate(s.currentPeriodEnd)}</span> },
      { key: "trialEndsAt", header: "Trial ends", render: (s) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(s.trialEndsAt)}</span> },
      {
        key: "actions",
        header: "",
        render: (s) => (
          <div className="flex items-center justify-end gap-2">
            <Button variant="outline" size="sm" onClick={() => setManageId(s.id)}>
              Manage
            </Button>
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setRenewId(s.id)}
              disabled={renewBusyId === s.id}
            >
              {renewBusyId === s.id ? "Renewing…" : "Renew"}
            </Button>
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setRepriceId(s.id)}
              disabled={repriceBusyId === s.id}
            >
              {repriceBusyId === s.id ? "Repricing…" : "Reprice"}
            </Button>
          </div>
        ),
        className: "text-right",
      },
    ],
    [renewBusyId, repriceBusyId, setManageId, setRenewId, setRepriceId]
  );

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  return (
    <>
      <PageHeader
        title="Subscriptions"
        description="Plan, billing cycle and lifecycle for every workspace subscription."
      />

      <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
        <div className="space-y-1.5">
          <Label htmlFor="sub-search" className="text-xs text-muted-foreground">Search</Label>
          <Input id="sub-search"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="Organization name or slug"
            className="h-9 w-full bg-card sm:w-72"
          />
        </div>
        <FilterSelect label="Status" value={status} onChange={(v) => applyFilter({ status: v === "ALL" ? undefined : v, page: undefined })} options={STATUS_OPTIONS} />
      </div>

      {error ? (
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable<SubscriptionDTO>
          columns={columns}
          rows={rows}
          loading={isLoading}
          rowKey={subscriptionRowKey}
          page={page}
          total={data?.total}
          pageSize={PAGE_SIZE}
          onPageChange={setPageUrl}
          emptyTitle="No subscriptions found"
          emptyDescription="Try a different status or search term."
        />
      )}

      <ManageSubscriptionDialog
        key={manageId ?? "none"}
        subscription={managed}
        planOptions={planOptions}
        onClose={() => setManageId(null)}
        onSaved={() => {
          queryClient.invalidateQueries({ queryKey: ["platform", "subscriptions"] });
          queryClient.invalidateQueries({ queryKey: ["platform", "dashboard"] });
        }}
      />

      <ConfirmDialog
        open={!!renewed}
        onOpenChange={(o) => !o && setRenewId(null)}
        title="Renew subscription?"
        description={
          renewed
            ? `Extends ${renewed.tenantName}'s period from ${fmtDate(renewed.currentPeriodEnd)} to ${fmtDate(
                addMonths(new Date(renewed.currentPeriodEnd), renewed.billingCycle === "YEARLY" ? 12 : 1).toISOString().split("T")[0]
              )} and records the renewal invoice at the subscription's snapshot terms. (In production this needs a verified gateway payment and will refuse until then; the console driver only records paid invoices outside production.)`
            : undefined
        }
        confirmLabel="Renew now"
        onConfirm={async () => {
          if (renewed) await renewMutation.mutateAsync(renewed.id);
        }}
      />

      <ConfirmDialog
        open={!!repricing}
        onOpenChange={(o) => !o && setRepriceId(null)}
        title="Reprice subscription?"
        description={
          repricing
            ? `Freezes the current ${repricing.planName} terms as a new entitlement snapshot for ${repricing.tenantName}. The workspace keeps working on these terms until the next explicit reprice or plan migration — future plan edits won't change it.`
            : undefined
        }
        confirmLabel="Reprice now"
        onConfirm={async () => {
          if (repricing) await repriceMutation.mutateAsync(repricing.id);
        }}
      />
    </>
  );
}
