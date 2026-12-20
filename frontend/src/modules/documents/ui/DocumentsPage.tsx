"use client";

// WorkZen HR — Documents module: categorized document library with
// visibility controls, expiry warnings, upload (drag-drop) and download,
// plus the issue #116 lifecycle surfaces: version history, expiry worklist,
// tenant-wide access trail, e-sign and the ESS vault.
import { useCallback, useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import {
  CalendarClock,
  ChevronLeft,
  ChevronRight,
  FolderLock,
  FolderOpen,
  History,
  Search,
  Upload,
} from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import type { DocumentDTO } from "@/modules/documents/types";
import type { ListResponse } from "@/shared/types/common.types";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlBool, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { CATEGORY_OPTIONS, PAGE_SIZE } from "./document-constants";
import { DocumentCard } from "./DocumentCard";
import { EmployeeVaultTab } from "./EmployeeVaultTab";
import { ExpiryWorklistDialog } from "./ExpiryWorklistDialog";
import { TenantAccessTrailDialog } from "./TenantAccessTrailDialog";
import { UploadDialog } from "./UploadDialog";

export default function DocumentsPage() {
  const session = useTenantSession();
  const planModules = session?.planModules;

  if (session?.tenant.features?.documents === false || (planModules && !planModules.includes("documents"))) {
    return (
      <>
        <PageHeader icon={FolderOpen} animate title="Documents" description="Policies, contracts and employee paperwork." />
        <RestrictedState what="use the documents module — it is not enabled on your plan" />
      </>
    );
  }

  return <DocumentsModule />;
}

function DocumentsModule() {
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "documents:write");
  // Management visibility for the append-only access trail (backend accepts
  // documents:write OR documents:read_all, plus document visibility).
  const canAudit = canWrite || hasPerm(permissions, "documents:read_all");

  // URL-backed list state (URL Batch 2): category / expiring / page derive
  // from route.query with defaults stripped (?expiring=1 when on). Search
  // text stays LOCAL (PII decision). Filter changes write ONE merged push
  // (filter + page reset — per-key setters would clobber via a stale query
  // snapshot; see employees.tsx writeParams rationale).
  const route = useRoute();
  const writeParams = useCallback(
    (patch: Record<string, string | undefined>, opts?: { replace?: boolean }) => {
      navigate(`${route.path}${buildQueryString(route.query, patch)}`, { replace: opts?.replace });
    },
    [route.path, route.query]
  );
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const [category] = useUrlString("category", "ALL");
  const [expiring] = useUrlBool("expiring", false);
  const [view, setView] = useUrlString("view", "library");
  const [search, setSearch] = useState("");
  const [uploadOpen, setUploadOpen] = useState(false);
  const [expiryOpen, setExpiryOpen] = useState(false);
  const [trailOpen, setTrailOpen] = useState(false);

  // Search + pagination are server-side (applied after visibility
  // filtering); `total` counts only documents visible to this caller.
  const documentsQ = useQuery({
    queryKey: ["documents", category, expiring, search.trim(), page],
    queryFn: () => {
      const params = new URLSearchParams({ page: String(page), pageSize: String(PAGE_SIZE) });
      if (category !== "ALL") params.set("category", category);
      // 30 days matches the card chip and the expiry worklist's attention window.
      if (expiring) {
        params.set("expiring", "1");
        params.set("days", "30");
      }
      const q = search.trim();
      if (q) params.set("search", q.slice(0, 120));
      return api.get<ListResponse<DocumentDTO>>(`/api/v1/tenant/documents?${params.toString()}`);
    },
    placeholderData: keepPreviousData,
  });
  const refetchDocuments = documentsQ.refetch;
  const handleRetry = useCallback(() => {
    void refetchDocuments();
  }, [refetchDocuments]);

  const rows = documentsQ.data?.rows ?? [];
  const total = documentsQ.data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const rangeStart = total === 0 ? 0 : (page - 1) * PAGE_SIZE + 1;
  const rangeEnd = Math.min(total, page * PAGE_SIZE);
  const hasFilters = category !== "ALL" || expiring || search.trim() !== "";

  return (
    <>
      <PageHeader
        icon={FolderOpen}
        title="Documents"
        description="Policies, contracts, offer letters and employee paperwork — all in one place."
      />

      <Tabs value={view === "vault" ? "vault" : "library"} onValueChange={(v) => setView(v)}>
        <TabsList aria-label="Documents views" className="h-auto flex-wrap">
          <TabsTrigger value="library">Library</TabsTrigger>
          <TabsTrigger value="vault">My documents</TabsTrigger>
        </TabsList>

        <TabsContent value="library" className="mt-4 space-y-4">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <div className="flex flex-1 flex-wrap items-end gap-3">
              <FilterSelect
                label="Category"
                value={category}
                onChange={(v) => writeParams({ category: v === "ALL" ? undefined : v, page: undefined })}
                options={CATEGORY_OPTIONS}
                placeholder="All categories"
              />
              <div className="flex h-9 items-center gap-2 pb-0.5">
                <Switch
                  id="expiring-toggle"
                  checked={expiring}
                  onCheckedChange={(v) => writeParams({ expiring: v ? "1" : undefined, page: undefined })}
                  aria-label="Show expiring only"
                />
                <Label htmlFor="expiring-toggle" className="text-sm text-muted-foreground">Expiring soon</Label>
              </div>
              <div className="relative min-w-44 flex-1 sm:max-w-60">
                <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
                <Input
                  value={search}
                  onChange={(e) => {
                    setSearch(e.target.value);
                    // Replace (not push) + navigate dedup: keystrokes at page 1
                    // are no-ops; the first keystroke from page>1 strips the
                    // param in place instead of spamming history per keystroke.
                    setPage(1, { replace: true });
                  }}
                  placeholder="Search documents…"
                  className="h-9 pl-8"
                  aria-label="Search documents"
                />
              </div>
            </div>
            <div className="flex flex-wrap gap-2">
              {canWrite && (
                <Button variant="outline" onClick={() => setExpiryOpen(true)}>
                  <CalendarClock className="mr-1.5 h-4 w-4" aria-hidden="true" /> Expiry worklist
                </Button>
              )}
              {canAudit && (
                <Button variant="outline" onClick={() => setTrailOpen(true)}>
                  <History className="mr-1.5 h-4 w-4" aria-hidden="true" /> Access trail
                </Button>
              )}
              {canWrite && (
                <Button onClick={() => setUploadOpen(true)}>
                  <Upload className="mr-1.5 h-4 w-4" aria-hidden="true" /> Upload document
                </Button>
              )}
            </div>
          </div>

          {documentsQ.error ? (
            <InlineErrorMessage message={documentsQ.error.message} error={documentsQ.error} onRetry={handleRetry} />
          ) : documentsQ.isLoading ? (
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
              {Array.from({ length: 8 }).map((_, i) => (
                <Skeleton key={i} className="h-40 w-full rounded-lg" />
              ))}
            </div>
          ) : rows.length === 0 ? (
            <EmptyState
              icon={FolderLock}
              title={hasFilters ? "No documents match your filters" : "No documents yet"}
              description={
                hasFilters
                  ? "Try clearing the search or filters."
                  : canWrite
                    ? "Upload the first policy or contract for your workspace."
                    : "Documents shared with you will appear here."
              }
              action={
                !hasFilters && total === 0 && canWrite ? (
                  <Button onClick={() => setUploadOpen(true)}><Upload className="mr-1.5 h-4 w-4" /> Upload document</Button>
                ) : undefined
              }
            />
          ) : (
            <>
              <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
                {rows.map((d) => (
                  <DocumentCard key={d.id} document={d} canWrite={canWrite} canAudit={canAudit} />
                ))}
              </div>
              <div className="flex items-center justify-between px-1 text-sm text-muted-foreground">
                <span>
                  {rangeStart}–{rangeEnd} of {total} document{total === 1 ? "" : "s"}
                </span>
                <div className="flex items-center gap-2">
                  <Button variant="outline" size="icon" aria-label="Previous page" disabled={page <= 1} onClick={() => setPage(Math.max(1, page - 1))}>
                    <ChevronLeft className="h-4 w-4" />
                  </Button>
                  <span className="tabular-nums">
                    Page {page} of {totalPages}
                  </span>
                  <Button variant="outline" size="icon" aria-label="Next page" disabled={page >= totalPages} onClick={() => setPage(Math.min(totalPages, page + 1))}>
                    <ChevronRight className="h-4 w-4" />
                  </Button>
                </div>
              </div>
            </>
          )}
        </TabsContent>

        <TabsContent value="vault" className="mt-4">
          <EmployeeVaultTab />
        </TabsContent>
      </Tabs>

      <UploadDialog open={uploadOpen} onOpenChange={setUploadOpen} />
      <ExpiryWorklistDialog open={expiryOpen} onOpenChange={setExpiryOpen} canWrite={canWrite} />
      <TenantAccessTrailDialog open={trailOpen} onOpenChange={setTrailOpen} />
    </>
  );
}
