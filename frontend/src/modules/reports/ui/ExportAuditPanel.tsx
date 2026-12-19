"use client";

// Reports — export audit (issue #114).
//
// Every report export writes `reports.exported` into tenant_audit_log. This
// panel is the reports-scoped view of that same trail (admins only, via
// audit:read), so "who exported what, when" is answerable without leaving the
// page. There is no separate audit store and no new endpoint.

import { useMemo, useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { FileClock } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime } from "@/shared/utils/format";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { AuditLogDTO } from "@/modules/platform-admin/types";
import type { ListResponse } from "@/shared/types/common.types";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { RestrictedState } from "@/components/shared/RestrictedState";

const EMPTY_ROWS: AuditLogDTO[] = [];
const PAGE_SIZE = 15;

export function ExportAuditPanel() {
  const permissions = usePermissions();
  const canAudit = hasPerm(permissions, "audit:read");
  const [page, setPage] = useState(1);

  const auditQ = useQuery({
    queryKey: ["report-export-audit", page],
    queryFn: ({ signal }) =>
      api.get<ListResponse<AuditLogDTO>>(
        `/api/v1/tenant/audit-logs?page=${page}&pageSize=${PAGE_SIZE}&search=${encodeURIComponent("reports.exported")}`,
        signal,
      ),
    enabled: canAudit,
    placeholderData: keepPreviousData,
  });

  const rows = useMemo(() => auditQ.data?.rows ?? EMPTY_ROWS, [auditQ.data]);
  const columns = useMemo<Column<AuditLogDTO>[]>(
    () => [
      { key: "when", header: "When", render: (row) => <span className="whitespace-nowrap text-xs">{fmtDateTime(row.createdAt)}</span> },
      { key: "actor", header: "Exported by", render: (row) => <span className="text-xs">{row.actorEmail}</span> },
      { key: "role", header: "Role", render: (row) => <span className="text-xs text-muted-foreground">{row.actorRole ?? "—"}</span> },
      { key: "report", header: "Report", render: (row) => <span className="font-mono text-xs">{row.entityId ?? "—"}</span> },
      { key: "summary", header: "What", render: (row) => <span className="text-sm">{row.summary}</span> },
    ],
    [],
  );

  if (!canAudit) {
    return (
      <RestrictedState what="view export history — it is visible to admins with audit access" />
    );
  }

  if (auditQ.error) {
    return <InlineErrorMessage message={auditQ.error.message} error={auditQ.error} onRetry={() => void auditQ.refetch()} />;
  }

  return (
    <div className="space-y-3">
      <div>
        <h2 className="text-sm font-semibold">Report exports</h2>
        <p className="text-xs text-muted-foreground">
          Every CSV export from this page is recorded here and in Settings → Audit log.
        </p>
      </div>
      <DataTable
        columns={columns}
        rows={rows}
        loading={auditQ.isLoading}
        rowKey={(row) => row.id}
        page={auditQ.data?.page}
        total={auditQ.data?.total}
        pageSize={PAGE_SIZE}
        onPageChange={setPage}
        emptyTitle="No exports yet"
        emptyDescription="Export a report and it will show up here with who, what and when."
        compact
      />
      <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
        <FileClock className="h-3.5 w-3.5" aria-hidden="true" />
        Audit entries are retained for compliance and cannot be edited or removed.
      </p>
    </div>
  );
}
