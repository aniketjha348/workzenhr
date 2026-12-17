"use client";

// Audit log tab — moved verbatim from `SettingsPage.tsx`.
import { useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { History, Search } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime } from "@/shared/utils/format";
import type { AuditLogDTO } from "@/modules/platform-admin/types";
import type { ListResponse } from "@/shared/types/common.types";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Input } from "@/components/ui/input";

// Stable empties/keys for the audit DataTable (fresh literals would defeat
// memoization on every render).
const EMPTY_AUDIT_ROWS: AuditLogDTO[] = [];
function auditRowKey(r: AuditLogDTO): string {
  return r.id;
}

export function AuditTab() {
  const [search, setSearch] = useState("");
  // Pattern A (deferred server search): the settled/deferred value drives
  // the query. Page stays LOCAL useState here (settings covered by a later
  // URL batch) — the ref-guarded effect below resets it once per settled
  // search change, mirroring the URL reset on the platform pages.
  const deferredSearch = useDeferredValue(search.trim());
  const prevDeferredSearchRef = useRef(deferredSearch);
  const [page, setPage] = useState(1);

  useEffect(() => {
    if (prevDeferredSearchRef.current === deferredSearch) return;
    prevDeferredSearchRef.current = deferredSearch;
    setPage(1);
  }, [deferredSearch]);

  const auditQ = useQuery({
    queryKey: ["tenant-audit", deferredSearch, page],
    queryFn: ({ signal }) =>
      api.get<ListResponse<AuditLogDTO>>(
        `/api/v1/tenant/audit-logs?page=${page}&pageSize=15${
          deferredSearch ? `&search=${encodeURIComponent(deferredSearch)}` : ""
        }`,
        signal
      ),
    placeholderData: keepPreviousData,
  });

  const auditRows = useMemo(() => auditQ.data?.rows ?? EMPTY_AUDIT_ROWS, [auditQ.data]);

  // Columns capture only module-level helpers (fmtDateTime), so an empty
  // dep list is correct.
  const auditColumns = useMemo<Column<AuditLogDTO>[]>(
    () => [
      { key: "when", header: "When", render: (r) => <span className="whitespace-nowrap text-xs">{fmtDateTime(r.createdAt)}</span> },
      { key: "actor", header: "Actor", render: (r) => <span className="text-xs">{r.actorEmail}</span> },
      { key: "role", header: "Role", render: (r) => <span className="text-xs text-muted-foreground">{r.actorRole ?? "—"}</span> },
      { key: "action", header: "Action", render: (r) => <span className="font-mono text-xs">{r.action}</span> },
      { key: "summary", header: "Summary", render: (r) => <span className="text-sm">{r.summary}</span> },
    ],
    []
  );

  return (
    <div className="space-y-4">
      <div className="relative max-w-sm">
        <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
        <Input
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search action, actor or summary…"
          className="h-9 pl-8"
          aria-label="Search audit log"
        />
      </div>

      {auditQ.error ? (
        <InlineErrorMessage message={auditQ.error.message} error={auditQ.error} onRetry={() => void auditQ.refetch()} />
      ) : (
        <DataTable
          columns={auditColumns}
          rows={auditRows}
          loading={auditQ.isLoading}
          rowKey={auditRowKey}
          page={auditQ.data?.page}
          total={auditQ.data?.total}
          pageSize={15}
          onPageChange={setPage}
          emptyTitle="No audit entries"
          emptyDescription={deferredSearch ? `Nothing matches "${deferredSearch}".` : "Workspace activity will be recorded here."}
          compact
        />
      )}
      <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
        <History className="h-3.5 w-3.5" />
        Audit entries are retained for compliance and cannot be edited or removed.
      </p>
    </div>
  );
}
