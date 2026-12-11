"use client";

// Platform organizations directory — search/filter, provisioning dialog with
// live slug availability check and temp-password handoff.
import { useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate } from "@/shared/utils/format";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { PlanDTO } from "@/modules/billing/types";
import type { TenantDTO } from "@/modules/platform-admin/types";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { CreateTenantDialog } from "./CreateTenantDialog";

const PAGE_SIZE = 15;

const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "SUSPENDED", label: "Suspended" },
  { value: "DELETED", label: "Deleted" },
];

/** Small square logo chip in the tenant's brand color. */
function TenantLogoChip({ logoText, name, brandColor }: { logoText: string | null; name: string; brandColor: string }) {
  const label = logoText || name.slice(0, 2).toUpperCase();
  return (
    <span
      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md text-xs font-bold text-white"
      style={{ backgroundColor: brandColor || "#059669" }}
    >
      {label}
    </span>
  );
}

// Tier-A module columns: renders capture only module-stable refs
// (TenantLogoChip, StatusBadge, fmtDate) — no component closures/setters.
const TENANT_COLUMNS: Column<TenantDTO>[] = [
  {
    key: "name",
    header: "Organization",
    render: (t) => (
      <div className="flex items-center gap-2.5">
        <TenantLogoChip logoText={t.logoText} name={t.name} brandColor={t.brandColor} />
        <div className="min-w-0">
          <p className="truncate font-medium">{t.name}</p>
          <p className="truncate text-xs text-muted-foreground">{t.ownerEmail}</p>
        </div>
      </div>
    ),
  },
  { key: "slug", header: "Address", render: (t) => <span className="text-muted-foreground">{t.slug}.workzenhr.example</span> },
  { key: "plan", header: "Plan", render: (t) => t.planName ?? "—" },
  { key: "subscriptionStatus", header: "Subscription", render: (t) => <StatusBadge value={t.subscriptionStatus} /> },
  { key: "employees", header: "Employees", render: (t) => t.employeeCount ?? 0, className: "tabular-nums" },
  { key: "createdAt", header: "Created", render: (t) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(t.createdAt)}</span> },
  { key: "status", header: "Status", render: (t) => <StatusBadge value={t.status} /> },
];

const EMPTY_TENANTS: TenantDTO[] = [];

function tenantRowKey(t: TenantDTO) {
  return t.id;
}

export default function TenantsPage() {
  const queryClient = useQueryClient();
  const [searchInput, setSearchInput] = useState("");
  // Pattern A (deferred server search): the settled/deferred value drives
  // the query; the page reset below fires once per settled change (employees.tsx
  // precedent). No render-phase navigate — that would setState the Router
  // mid-render; the effect + ref guard preserves a cold-loaded ?page=.
  const deferredSearch = useDeferredValue(searchInput.trim());
  const prevDeferredSearchRef = useRef(deferredSearch);
  // URL-backed list state (defaults stripped from the URL): ?status=&planKey=&page=
  const route = useRoute();
  const [status] = useUrlString("status", "ALL");
  const [planKey] = useUrlString("planKey", "ALL");
  const [pageParam, setPageUrl] = useUrlInt("page", 1);
  const page = Math.max(1, pageParam);
  const [createOpen, setCreateOpen] = useState(false);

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
  if (planKey !== "ALL") params.set("planKey", planKey);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "tenants", { search: deferredSearch, status, planKey, page }],
    queryFn: ({ signal }) => api.get<ListResponse<TenantDTO>>(`/api/v1/platform/tenants?${params.toString()}`, signal),
    placeholderData: keepPreviousData,
  });

  const { data: plansData } = useQuery({
    queryKey: ["platform", "plans"],
    queryFn: () => api.get<{ rows: PlanDTO[] }>("/api/v1/platform/plans"),
  });
  const planOptions = useMemo(
    () => (plansData?.rows ?? []).filter((p) => p.isActive).map((p) => ({ value: p.key, label: p.name })),
    [plansData]
  );

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);
  const handleRowClick = useCallback((t: TenantDTO) => {
    navigate(`/admin/tenants/${t.id}`);
  }, []);

  return (
    <>
      <PageHeader
        title="Organizations"
        description="Every tenant workspace on the platform — provision, inspect and control access."
        actions={
          <Button onClick={() => setCreateOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> New organization
          </Button>
        }
      />

      <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
        <div className="space-y-1.5">
          <Label htmlFor="org-search" className="text-xs text-muted-foreground">Search</Label>
          <Input id="org-search"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="Name, slug or owner email"
            className="h-9 w-full bg-card sm:w-72"
          />
        </div>
        <FilterSelect label="Status" value={status} onChange={(v) => applyFilter({ status: v === "ALL" ? undefined : v, page: undefined })} options={STATUS_OPTIONS} />
        <FilterSelect label="Plan" value={planKey} onChange={(v) => applyFilter({ planKey: v === "ALL" ? undefined : v, page: undefined })} options={planOptions} placeholder="All plans" />
      </div>

      {error ? (
        <InlineErrorMessage message={(error as Error).message} onRetry={handleRetry} />
      ) : (
        <DataTable<TenantDTO>
          columns={TENANT_COLUMNS}
          rows={data?.rows ?? EMPTY_TENANTS}
          loading={isLoading}
          rowKey={tenantRowKey}
          onRowClick={handleRowClick}
          page={page}
          total={data?.total}
          pageSize={PAGE_SIZE}
          onPageChange={setPageUrl}
          emptyTitle="No organizations found"
          emptyDescription="Try adjusting the filters, or provision a new workspace."
        />
      )}

      <CreateTenantDialog
        key={createOpen ? "create-open" : "create-closed"}
        open={createOpen}
        onOpenChange={setCreateOpen}
        planOptions={planOptions}
        defaultPlanKey={planKey !== "ALL" ? planKey : undefined}
        onCreated={() => queryClient.invalidateQueries({ queryKey: ["platform", "tenants"] })}
      />
    </>
  );
}
