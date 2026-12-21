"use client";

// Assets register — list sections split from `AssetsPage.tsx`
// (behavior-preserving): the memoized empty state, the KPI stat cards,
// and the search/filter toolbar. Page-level queries/state stay in the page;
// these take them as props.
import { useMemo } from "react";
import type { UseQueryResult } from "@tanstack/react-query";
import { Archive, Boxes, Laptop, PackageCheck, Plus, UserCheck } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { MetricCard } from "@/components/shared/MetricCard";
import { CATEGORY_OPTIONS, STATUS_OPTIONS } from "./asset-constants";

export function useAssetEmptyState({
  canManage,
  hasFilters,
  onAddAsset,
}: {
  canManage: boolean;
  hasFilters: boolean;
  onAddAsset: () => void;
}) {
  // Memoized rich empty state (original icon/title/description/action):
  // deps are primitive booleans + the stable opener only, so the element
  // identity survives keystrokes and pagination.
  return useMemo(
    () => (
      <EmptyState
        icon={Laptop}
        title="No assets found"
        description={
          hasFilters
            ? "Try clearing the search or filters."
            : canManage
              ? "Register your first asset to start tracking allocations."
              : "Your organization has not registered any assets yet."
        }
        action={
          canManage && !hasFilters && (
            <Button onClick={onAddAsset}>
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> Add asset
            </Button>
          )
        }
      />
    ),
    [canManage, hasFilters, onAddAsset]
  );
}

export function AssetStatsSection({
  stats,
  onRetry,
}: {
  stats: UseQueryResult<
    { total: number; available: number; assigned: number; retired: number },
    Error
  >;
  onRetry: () => void;
}) {
  const s = stats.data;

  return (
    <>
      {stats.isError ? (
        <InlineErrorMessage message={stats.error.message} error={stats.error} onRetry={onRetry} />
      ) : !s ? (
        <KpiSkeleton count={4} />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <MetricCard label="Total assets" value={s.total} icon={Boxes} iconColor="text-primary-strong" iconBgColor="bg-primary/10" description="In the register" />
          <MetricCard label="Allocated" value={s.assigned} icon={UserCheck} iconColor="text-info" iconBgColor="bg-info-subtle" description="With employees" />
          <MetricCard label="Available" value={s.available} icon={PackageCheck} iconColor="text-success" iconBgColor="bg-success-subtle" description="Ready to assign" />
          <MetricCard label="Retired" value={s.retired} icon={Archive} iconColor="text-muted-foreground" iconBgColor="bg-muted" description="Archived assets" />
        </div>
      )}
    </>
  );
}

export function AssetFilters({
  searchInput,
  onSearchChange,
  status,
  category,
  onStatusChange,
  onCategoryChange,
}: {
  searchInput: string;
  onSearchChange: (value: string) => void;
  status: string;
  category: string;
  onStatusChange: (value: string) => void;
  onCategoryChange: (value: string) => void;
}) {
  return (
    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
      <Input
        value={searchInput}
        onChange={(e) => onSearchChange(e.target.value)}
        placeholder="Search name, serial, make or model…"
        className="h-11 bg-card"
        aria-label="Search assets"
      />
      <FilterSelect
        label="Status"
        value={status}
        onChange={onStatusChange}
        options={STATUS_OPTIONS}
        placeholder="All statuses"
      />
      <FilterSelect
        label="Category"
        value={category}
        onChange={onCategoryChange}
        options={CATEGORY_OPTIONS}
        placeholder="All categories"
      />
    </div>
  );
}
