"use client";

// Platform audit trail — searchable, actor-filtered log with pagination.
import { useCallback, useDeferredValue, useEffect, useRef, useState } from "react";
import { ScrollText } from "lucide-react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime } from "@/shared/utils/format";
import { useUrlInt } from "@/shared/utils/use-url-state.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { AuditLogDTO } from "@/modules/platform-admin/types";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const PAGE_SIZE = 15;

// Tier-A module columns: renders capture only the module-stable fmtDateTime
// helper — no component closures.
const AUDIT_COLUMNS: Column<AuditLogDTO>[] = [
  { key: "createdAt", header: "When", render: (a) => <span className="whitespace-nowrap text-muted-foreground">{fmtDateTime(a.createdAt)}</span> },
  { key: "actorEmail", header: "Actor", render: (a) => <span className="font-medium">{a.actorEmail}</span> },
  { key: "action", header: "Action", render: (a) => <code className="rounded bg-muted px-1.5 py-0.5 font-mono text-xs">{a.action}</code> },
  { key: "summary", header: "Summary", render: (a) => <span className="text-sm leading-snug">{a.summary}</span> },
  { key: "entityType", header: "Entity", render: (a) => (a.entityType ? <span className="text-muted-foreground">{a.entityType}</span> : "—") },
];

const EMPTY_AUDIT_LOGS: AuditLogDTO[] = [];

function auditLogRowKey(a: AuditLogDTO) {
  return a.id;
}

export default function AuditLogsPage() {
  const [searchInput, setSearchInput] = useState("");
  const [actorInput, setActorInput] = useState("");
  // Pattern A (deferred server search): settled/deferred values drive the
  // query; the single prev-key page reset below fires once per settled
  // change of either input (employees.tsx precedent). No render-phase
  // navigate; the ref guard preserves a cold-loaded ?page=.
  const deferredSearch = useDeferredValue(searchInput.trim());
  const deferredActor = useDeferredValue(actorInput.trim().toLowerCase());
  const prevDeferredKeyRef = useRef(`${deferredSearch}\u0000${deferredActor}`);
  // URL-backed pagination (default stripped from the URL): ?page=
  // Search/actor are free-text inputs and stay local (PII decision).
  const [pageParam, setPageUrl] = useUrlInt("page", 1);
  const page = Math.max(1, pageParam);

  // Settled change of either input resets URL page=1 with replace, once
  // per settled change (single prev-key covers both inputs).
  useEffect(() => {
    const key = `${deferredSearch}\u0000${deferredActor}`;
    if (prevDeferredKeyRef.current === key) return;
    prevDeferredKeyRef.current = key;
    setPageUrl(1, { replace: true });
  }, [deferredSearch, deferredActor, setPageUrl]);

  const params = new URLSearchParams({ page: String(page), pageSize: String(PAGE_SIZE) });
  if (deferredSearch) params.set("search", deferredSearch);
  if (deferredActor) params.set("actor", deferredActor);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "audit-logs", { search: deferredSearch, actor: deferredActor, page }],
    queryFn: ({ signal }) => api.get<ListResponse<AuditLogDTO>>(`/api/v1/platform/audit-logs?${params.toString()}`, signal),
    placeholderData: keepPreviousData,
  });

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  return (
    <>
      <PageHeader icon={ScrollText} animate
        title="Audit logs"
        description="Immutable record of every administrative action taken in the platform console."
      />

      <div className="flex flex-col gap-3 rounded-lg border border-border bg-card p-3 shadow-xs sm:flex-row sm:items-end">
        <div className="space-y-1">
          <Label htmlFor="audit-search" className="text-2xs font-medium uppercase tracking-wider text-muted-foreground">Search</Label>
          <Input id="audit-search"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="Summary or action"
            className="h-10 w-full bg-muted/40 sm:w-72"
          />
        </div>
        <div className="space-y-1">
          <Label htmlFor="audit-actor" className="text-2xs font-medium uppercase tracking-wider text-muted-foreground">Actor</Label>
          <Input id="audit-actor"
            value={actorInput}
            onChange={(e) => setActorInput(e.target.value)}
            placeholder="Actor email"
            className="h-10 w-full bg-muted/40 sm:w-72"
          />
        </div>
      </div>

      {error ? (
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable<AuditLogDTO>
          columns={AUDIT_COLUMNS}
          rows={data?.rows ?? EMPTY_AUDIT_LOGS}
          loading={isLoading}
          rowKey={auditLogRowKey}
          page={page}
          total={data?.total}
          pageSize={PAGE_SIZE}
          onPageChange={setPageUrl}
          emptyTitle="No audit entries"
          emptyDescription="No administrative actions match these filters."
        />
      )}
    </>
  );
}
