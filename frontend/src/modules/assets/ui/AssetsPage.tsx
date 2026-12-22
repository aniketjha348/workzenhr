"use client";

// Assets page — company asset register (assets:read). Register new assets,
// allocate them to employees, record returns and retirements; all mutations
// are gated behind assets:manage (read-only viewers get data only).

import { useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Boxes, Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { AssetDTO } from "@/modules/assets/types";
import type { ListResponse } from "@/shared/types/common.types";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import { ASSETS_URL, EMPTY_ROWS, assetRowKey } from "./asset-constants";
import { AssetFormDialog } from "./AssetFormDialog";
import { AllocateDialog } from "./AllocateDialog";
import { ReturnDialog } from "./ReturnDialog";
import { AssetDetailDialog } from "./AssetDetailDialog";
import { useAssetColumns } from "./use-asset-columns";
import { AssetFilters, AssetStatsSection, useAssetEmptyState } from "./AssetListSections";

export default function AssetsPage() {
  const permissions = usePermissions();
  const canRead = hasPerm(permissions, "assets:read");
  const canManage = hasPerm(permissions, "assets:manage");

  const qc = useQueryClient();

  // Filters are applied server-side (`q` matches name / serial / make / model).
  // Pattern A: deferred search goes straight into the query key (no
  // debounce effect + mirrored state); typing stays urgent while the
  // server query settles behind it.
  // URL-backed list state (URL Batch 2; rationale mirrors employees.tsx):
  // page/status/category derive from route.query, defaults stripped. Search
  // stays LOCAL (PII decision). The settled-search page reset is an effect
  // writing page=1 with REPLACE — never navigate during render (navigate
  // dispatches popstate synchronously into the Router's state while this
  // component renders). The ref guard skips mount/page-only changes, so it
  // fires exactly once per settled search change, with no history spam.
  const route = useRoute();
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const [status] = useUrlString("status", "ALL");
  const [category] = useUrlString("category", "ALL");

  const [searchInput, setSearchInput] = useState("");
  const deferredSearch = useDeferredValue(searchInput.trim());
  const prevDeferredSearchRef = useRef(deferredSearch);
  useEffect(() => {
    if (prevDeferredSearchRef.current === deferredSearch) return;
    prevDeferredSearchRef.current = deferredSearch;
    setPage(1, { replace: true });
  }, [deferredSearch, setPage]);

  // One merged navigate for filter + page-reset patches (per-key URL setters
  // merge into a stale render-time query snapshot and would clobber each other).
  const writeParams = useCallback(
    (patch: Record<string, string | undefined>, opts?: { replace?: boolean }) => {
      navigate(`${route.path}${buildQueryString(route.query, patch)}`, { replace: opts?.replace });
    },
    [route.path, route.query]
  );

  // Dialog state
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<AssetDTO | null>(null);
  const [allocating, setAllocating] = useState<AssetDTO | null>(null);
  const [returning, setReturning] = useState<AssetDTO | null>(null);
  const [viewing, setViewing] = useState<AssetDTO | null>(null);
  const [retiring, setRetiring] = useState<AssetDTO | null>(null);
  const [deleting, setDeleting] = useState<AssetDTO | null>(null);

  // Stable row-action handlers: each receives the row as an argument at
  // click time, so a second row's menu can never hit a stale closure.
  const handleView = useCallback((a: AssetDTO) => setViewing(a), [setViewing]);
  const handleEdit = useCallback(
    (a: AssetDTO) => {
      setEditing(a);
      setFormOpen(true);
    },
    [setEditing, setFormOpen]
  );
  const handleAllocate = useCallback((a: AssetDTO) => setAllocating(a), [setAllocating]);
  const handleReturn = useCallback((a: AssetDTO) => setReturning(a), [setReturning]);
  const handleRetire = useCallback((a: AssetDTO) => setRetiring(a), [setRetiring]);
  const handleDelete = useCallback((a: AssetDTO) => setDeleting(a), [setDeleting]);

  // Stable "Add asset" opener shared by the empty-state action button.
  const handleAddAsset = useCallback(() => {
    setEditing(null);
    setFormOpen(true);
  }, [setEditing, setFormOpen]);

  // Exact status counts from the `total` of scoped queries (payloads of 1 row).
  const stats = useQuery({
    queryKey: ["assets", "stats"],
    queryFn: async () => {
      const [all, available, assigned, retired] = await Promise.all([
        api.get<ListResponse<AssetDTO>>(`${ASSETS_URL}?pageSize=1`),
        api.get<ListResponse<AssetDTO>>(`${ASSETS_URL}?status=AVAILABLE&pageSize=1`),
        api.get<ListResponse<AssetDTO>>(`${ASSETS_URL}?status=ASSIGNED&pageSize=1`),
        api.get<ListResponse<AssetDTO>>(`${ASSETS_URL}?status=RETIRED&pageSize=1`),
      ]);
      return { total: all.total, available: available.total, assigned: assigned.total, retired: retired.total };
    },
    enabled: canRead,
  });

  const listParams = new URLSearchParams({ page: String(page), pageSize: "15" });
  if (deferredSearch) listParams.set("q", deferredSearch);
  if (status !== "ALL") listParams.set("status", status);
  if (category !== "ALL") listParams.set("category", category);

  const list = useQuery({
    queryKey: ["assets", "list", { search: deferredSearch, status, category, page }],
    queryFn: ({ signal }) => api.get<ListResponse<AssetDTO>>(`${ASSETS_URL}?${listParams.toString()}`, signal),
    placeholderData: keepPreviousData,
    enabled: canRead,
  });

  const rows = useMemo(() => list.data?.rows ?? EMPTY_ROWS, [list.data]);
  const refetchStats = stats.refetch;
  const handleStatsRetry = useCallback(() => {
    void refetchStats();
  }, [refetchStats]);
  const refetchList = list.refetch;
  const handleListRetry = useCallback(() => {
    void refetchList();
  }, [refetchList]);

  function invalidateAssets() {
    void qc.invalidateQueries({ queryKey: ["assets"] });
  }

  const retire = useMutation({
    mutationFn: (id: string) => api.patch(`${ASSETS_URL}/${id}`, { status: "RETIRED" }),
    onSuccess: () => {
      toast.success("Asset retired.");
      setRetiring(null);
      invalidateAssets();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`${ASSETS_URL}/${id}`),
    onSuccess: () => {
      toast.success("Asset deleted.");
      setDeleting(null);
      invalidateAssets();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = useAssetColumns({
    canManage,
    onView: handleView,
    onEdit: handleEdit,
    onAllocate: handleAllocate,
    onReturn: handleReturn,
    onRetire: handleRetire,
    onDelete: handleDelete,
  });

  const hasFilters = Boolean(deferredSearch) || status !== "ALL" || category !== "ALL";
  const emptyState = useAssetEmptyState({ canManage, hasFilters, onAddAsset: handleAddAsset });

  if (!canRead) {
    return (
      <>
        <PageHeader icon={Boxes} animate title="Assets" description="Company asset register and allocations." />
        <RestrictedState what="view the asset register" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        icon={Boxes}
        title="Assets"
        description="Register laptops, phones and other equipment — track who holds what."
        actions={
          canManage && (
            <Button
              onClick={() => {
                setEditing(null);
                setFormOpen(true);
              }}
            >
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> Add asset
            </Button>
          )
        }
      />

      <AssetStatsSection stats={stats} onRetry={handleStatsRetry} />

      <AssetFilters
        searchInput={searchInput}
        onSearchChange={setSearchInput}
        status={status}
        category={category}
        onStatusChange={(v) => writeParams({ status: v === "ALL" ? undefined : v, page: undefined })}
        onCategoryChange={(v) => writeParams({ category: v === "ALL" ? undefined : v, page: undefined })}
      />

      {list.isError ? (
        <InlineErrorMessage message={list.error.message} error={list.error} onRetry={handleListRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={list.isLoading}
          rowKey={assetRowKey}
          page={page}
          total={list.data?.total}
          pageSize={15}
          onPageChange={setPage}
          compact
          emptyState={emptyState}
        />
      )}

      <AssetFormDialog open={formOpen} onOpenChange={setFormOpen} asset={editing} />

      <AllocateDialog asset={allocating} onClose={() => setAllocating(null)} />

      <ReturnDialog asset={returning} onClose={() => setReturning(null)} />

      <AssetDetailDialog asset={viewing} open={Boolean(viewing)} onOpenChange={(o) => !o && setViewing(null)} />

      <ConfirmDialog
        open={Boolean(retiring)}
        onOpenChange={(o) => !o && setRetiring(null)}
        title={`Retire "${retiring?.name ?? ""}"?`}
        description="Retired assets stay in the register for reference but can no longer be allocated."
        confirmLabel="Retire asset"
        onConfirm={async () => {
          if (retiring) await retire.mutateAsync(retiring.id);
        }}
      />

      <ConfirmDialog
        open={Boolean(deleting)}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={`Delete "${deleting?.name ?? ""}"?`}
        description="The asset is removed from the register. Past assignments remain in the audit trail."
        confirmLabel="Delete asset"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </>
  );
}
