"use client";

// Platform organizations directory — search/filter, provisioning dialog with
// live slug availability check and temp-password handoff.
import { useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { Boxes, Building2, Calendar, ExternalLink, LayoutGrid, LayoutList, Mail, Plus, Search } from "lucide-react";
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
import { TenantModulesModal } from "./TenantModulesModal";
import { EmptyState } from "@/components/shared/EmptyState";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import { TenantLogoChip } from "./TenantLogoChip";
import { tenantAddress, useTenantBaseDomain } from "./tenant-address";

const PAGE_SIZE = 15;

const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "SUSPENDED", label: "Suspended" },
  { value: "DELETED", label: "Deleted" },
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
  const [viewMode, setViewMode] = useState<"table" | "card">("table");
  const [modulesTarget, setModulesTarget] = useState<TenantDTO | null>(null);
  // Create-tenant is OPERATIONS+ on the backend (PlatformTenantController);
  // hide the entry for SUPPORT instead of letting them hit a 403.
  const canCreateTenant = hasPlatformRank(usePlatformSession()?.user.role, "OPERATIONS");
  const actionParam = route.query.action;
  const effectiveCreateOpen = createOpen || actionParam === "new";
  const handleCreateOpenChange = useCallback(
    (next: boolean) => {
      setCreateOpen(next);
      if (!next && actionParam === "new") {
        navigate(`${route.path}${buildQueryString(route.query, { action: undefined })}`, { replace: true });
      }
    },
    [actionParam, route.path, route.query],
  );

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

  const { data: plansData, isError: plansError, error: plansErr, refetch: refetchPlans } = useQuery({
    queryKey: ["platform", "plans"],
    queryFn: () => api.get<{ rows: PlanDTO[] }>("/api/v1/platform/plans"),
  });
  const planOptions = useMemo(
    () => (plansData?.rows ?? []).filter((p) => p.isActive).map((p) => ({ value: p.key, label: p.name })),
    [plansData]
  );

  const baseDomain = useTenantBaseDomain();
  const tenantColumns = useMemo<Column<TenantDTO>[]>(
    () => [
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
      { key: "slug", header: "Address", render: (t) => <span className="text-muted-foreground">{tenantAddress(t.slug, baseDomain)}</span> },
      { key: "plan", header: "Plan", render: (t) => t.planName ?? "—" },
      { key: "subscriptionStatus", header: "Subscription", render: (t) => <StatusBadge value={t.subscriptionStatus} /> },
      { key: "employees", header: "Employees", render: (t) => t.employeeCount ?? 0, className: "tabular-nums" },
      { key: "createdAt", header: "Created", render: (t) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(t.createdAt)}</span> },
      { key: "status", header: "Status", render: (t) => <StatusBadge value={t.status} /> },
      {
        key: "modules",
        header: "",
        render: (t) => (
          <Button
            variant="ghost"
            size="sm"
            data-compact=""
            onClick={(e) => {
              e.stopPropagation();
              setModulesTarget(t);
            }}
            className="h-6 px-1.5 text-2xs"
          >
            <Boxes className="h-3 w-3" aria-hidden="true" /> Modules
          </Button>
        ),
      },
    ],
    [baseDomain],
  );

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);
  const handleRowClick = useCallback((t: TenantDTO) => {
    navigate(`/admin/tenants/${t.id}`);
  }, []);

  return (
    <>
      <PageHeader icon={Building2} animate
        title="Organizations"
        description="Every tenant workspace on the platform — provision, inspect and control access."
        actions={
          canCreateTenant ? (
            <Button onClick={() => setCreateOpen(true)}>
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New organization
            </Button>
          ) : undefined
        }
      />

      <div className="flex flex-col gap-3 rounded-lg border border-border bg-card p-3 shadow-xs sm:flex-row sm:items-end">
        <div className="flex-1 space-y-1">
          <Label htmlFor="org-search" className="text-2xs font-medium uppercase tracking-wider text-muted-foreground">Search</Label>
          <div className="relative">
            <Search
              className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-muted-foreground"
              aria-hidden="true"
            />
            <Input
              id="org-search"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              placeholder="Name, slug or owner email"
              autoCapitalize="none"
              autoCorrect="off"
              spellCheck={false}
              className="h-10 w-full bg-muted/40 pl-8"
            />
          </div>
        </div>
        <FilterSelect label="Status" value={status} onChange={(v) => applyFilter({ status: v === "ALL" ? undefined : v, page: undefined })} options={STATUS_OPTIONS} />
        <FilterSelect label="Plan" value={planKey} onChange={(v) => applyFilter({ planKey: v === "ALL" ? undefined : v, page: undefined })} options={planOptions} placeholder="All plans" />
        <div className="inline-flex h-10 shrink-0 items-center rounded-lg border border-border bg-muted/40 p-0.5" role="group" aria-label="View mode">
          <button
            type="button"
            data-compact=""
            aria-label="Table view"
            onClick={() => setViewMode("table")}
            aria-pressed={viewMode === "table"}
            title="Table view"
            className={cn(
              "inline-flex h-full items-center justify-center rounded-md px-2 text-xs outline-none transition-colors focus-visible:ring-2 focus-visible:ring-ring",
              viewMode === "table" ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground",
            )}
          >
            <LayoutList className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
          <button
            type="button"
            data-compact=""
            aria-label="Card grid view"
            onClick={() => setViewMode("card")}
            aria-pressed={viewMode === "card"}
            title="Card grid view"
            className={cn(
              "inline-flex h-full items-center justify-center rounded-md px-2 text-xs outline-none transition-colors focus-visible:ring-2 focus-visible:ring-ring",
              viewMode === "card" ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground",
            )}
          >
            <LayoutGrid className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        </div>
      </div>

      {plansError && (
        <InlineErrorMessage
          message={`Could not load plan filters: ${(plansErr as Error)?.message ?? "Request failed"}`}
          error={plansErr}
          onRetry={() => void refetchPlans()}
        />
      )}

      {error ? (
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      ) : viewMode === "card" ? (
        isLoading ? (
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
            {Array.from({ length: 8 }).map((_, i) => <Skeleton key={i} className="h-32 w-full rounded-lg" />)}
          </div>
        ) : (data?.rows ?? EMPTY_TENANTS).length === 0 ? (
          <EmptyState
            icon={Building2}
            title="No organizations found"
            description="Try adjusting the filters, or provision a new workspace."
          />
        ) : (
          <div className="space-y-3">
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
              {(data?.rows ?? EMPTY_TENANTS).map((t) => (
                <div
                  key={t.id}
                  className="flex flex-col rounded-lg border border-border bg-card p-3.5 shadow-xs transition-[border-color,box-shadow,transform] hover:border-primary/35 hover:shadow-pop"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex min-w-0 items-center gap-2.5">
                      <TenantLogoChip logoText={t.logoText} name={t.name} brandColor={t.brandColor} />
                      <div className="min-w-0">
                        <p className="truncate text-xs font-semibold text-foreground">{t.name}</p>
                        <p className="truncate text-2xs text-muted-foreground">{tenantAddress(t.slug, baseDomain)}</p>
                      </div>
                    </div>
                    <StatusBadge value={t.status} />
                  </div>
                  <div className="mt-2.5 space-y-1 text-2xs text-muted-foreground">
                    <p className="flex items-center gap-1.5 truncate"><Mail className="h-3 w-3 shrink-0" aria-hidden="true" /> {t.ownerEmail}</p>
                    <p className="flex items-center gap-1.5"><Calendar className="h-3 w-3 shrink-0" aria-hidden="true" /> {fmtDate(t.createdAt)} · {t.employeeCount ?? 0} emp</p>
                  </div>
                  <div className="mt-2.5 flex items-center justify-between gap-1.5 border-t border-border/60 pt-2">
                    <span className="truncate text-2xs font-medium text-muted-foreground">{t.planName ?? "No plan"}</span>
                    <div className="flex items-center gap-1">
                      <Button variant="ghost" size="sm" onClick={() => setModulesTarget(t)}>
                        <Boxes className="mr-1 h-3 w-3" aria-hidden="true" /> Modules
                      </Button>
                      <Button variant="outline" size="sm" onClick={() => handleRowClick(t)}>
                        <ExternalLink className="mr-1 h-3 w-3" aria-hidden="true" /> Open
                      </Button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
            {(data?.total ?? 0) > PAGE_SIZE && (
              <div className="flex items-center justify-between rounded-lg border border-border bg-card px-3.5 py-2 text-xs text-muted-foreground">
                <span>Page {page} of {Math.max(1, Math.ceil((data?.total ?? 0) / PAGE_SIZE))} · {data?.total ?? 0} organizations</span>
                <div className="flex items-center gap-1.5">
                  <Button variant="outline" size="sm" disabled={page <= 1} onClick={() => setPageUrl(page - 1)}>Previous</Button>
                  <Button variant="outline" size="sm" disabled={page * PAGE_SIZE >= (data?.total ?? 0)} onClick={() => setPageUrl(page + 1)}>Next</Button>
                </div>
              </div>
            )}
          </div>
        )
      ) : (
        <DataTable<TenantDTO>
          columns={tenantColumns}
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

      <TenantModulesModal tenant={modulesTarget} canEdit={canCreateTenant} onClose={() => setModulesTarget(null)} />

      <CreateTenantDialog
        key={effectiveCreateOpen ? "create-open" : "create-closed"}
        open={effectiveCreateOpen}
        onOpenChange={handleCreateOpenChange}
        planOptions={planOptions}
        defaultPlanKey={planKey !== "ALL" ? planKey : undefined}
        onCreated={() => queryClient.invalidateQueries({ queryKey: ["platform", "tenants"] })}
      />
    </>
  );
}
