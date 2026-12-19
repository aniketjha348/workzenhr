"use client";

// ---------- "My requests" tab (letters:request) ----------

import { useCallback, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { FileText, Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { LetterRequestDTO, LetterTemplateDTO } from "@/modules/documents/types";
import type { ListResponse } from "@/shared/types/common.types";
import { fmtDate } from "@/shared/utils/format";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { LetterKindBadge } from "./LetterKindBadge";
import { LetterModal } from "./LetterModal";
import { RequestLetterDialog } from "./RequestLetterDialog";
import { signatureStatusLabel } from "../document-lifecycle";
import { EMPTY_LETTER_ROWS, letterRequestRowKey } from "./letter-request-shared";

export function MyRequestsTab() {
  const qc = useQueryClient();
  const session = useTenantSession();
  const tenantName = session?.tenant.name ?? "Your company";

  // URL-backed (URL Batch 2): status/page use the SAME param names in the
  // mine/all tabs, so the filter carries across the switch. One merged push
  // for filter + page reset (see employees.tsx writeParams rationale).
  const route = useRoute();
  const writeParams = useCallback(
    (patch: Record<string, string | undefined>) => {
      navigate(`${route.path}${buildQueryString(route.query, patch)}`);
    },
    [route.path, route.query]
  );
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const [statusFilter] = useUrlString("status", "ALL");
  const [requestOpen, setRequestOpen] = useState(false);
  const [viewing, setViewing] = useState<LetterRequestDTO | null>(null);

  const params = new URLSearchParams({ scope: "mine", page: String(page), pageSize: "15" });
  if (statusFilter !== "ALL") params.set("status", statusFilter);

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["letters", "requests", "mine", statusFilter, page],
    queryFn: () => api.get<ListResponse<LetterRequestDTO>>(`/api/v1/tenant/letters/requests?${params.toString()}`),
    placeholderData: keepPreviousData,
  });
  const rows = useMemo(() => data?.rows ?? EMPTY_LETTER_ROWS, [data]);
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  // The API hides inactive templates from non-managers; managers see all, so
  // filter to active for the request picker either way.
  const { data: templates, isLoading: templatesLoading, error: templatesError, refetch: refetchTemplates } = useQuery({
    queryKey: ["letters", "templates"],
    queryFn: () => api.get<{ rows: LetterTemplateDTO[] }>("/api/v1/tenant/letters/templates"),
  });
  const activeTemplates = (templates?.rows ?? []).filter((t) => t.active);

  const createRequest = useMutation({
    mutationFn: (input: { templateId: string; note?: string }) =>
      api.post("/api/v1/tenant/letters/requests", input),
    onSuccess: () => {
      toast.success("Letter request submitted for review.");
      setRequestOpen(false);
      qc.invalidateQueries({ queryKey: ["letters"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = useMemo<Column<LetterRequestDTO>[]>(() => [
    { key: "createdAt", header: "Requested", render: (r) => <span className="whitespace-nowrap">{fmtDate(r.createdAt)}</span> },
    {
      key: "letter",
      header: "Letter",
      render: (r) => (
        <div className="min-w-0 space-y-1">
          <p className="truncate font-medium">{r.templateName}</p>
          <LetterKindBadge kind={r.kind} />
        </div>
      ),
    },
    { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
    {
      key: "serialNumber",
      header: "Serial no.",
      render: (r) =>
        r.serialNumber ? <span className="whitespace-nowrap font-mono text-xs">{r.serialNumber}</span> : <span className="text-muted-foreground">—</span>,
    },
    {
      key: "signature",
      header: "Signature",
      render: (r) =>
        r.signatureStatus ? (
          <span className="whitespace-nowrap text-xs">{signatureStatusLabel(r.signatureStatus)}</span>
        ) : (
          <span className="text-muted-foreground">—</span>
        ),
    },
    {
      key: "reviewNote",
      header: "HR note",
      render: (r) =>
        r.reviewNote ? (
          <span className="line-clamp-1 max-w-44 text-muted-foreground" title={r.reviewNote}>
            {r.reviewNote}
          </span>
        ) : (
          <span className="text-muted-foreground">—</span>
        ),
    },
    {
      key: "actions",
      header: "",
      className: "w-28 text-right",
      render: (r) =>
        r.status === "ISSUED" ? (
          <Button variant="outline" size="sm" onClick={() => setViewing(r)}>
            <FileText className="mr-1 h-3.5 w-3.5" /> View letter
          </Button>
        ) : (
          <span className="text-muted-foreground">—</span>
        ),
    },
  ], [setViewing]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <p className="pb-2 text-sm text-muted-foreground">
          {data ? `${data.total} request${data.total === 1 ? "" : "s"}` : "Loading requests…"}
        </p>
        <div className="flex flex-wrap items-end gap-3">
          <FilterSelect
            label="Status"
            value={statusFilter}
            onChange={(v) => writeParams({ status: v === "ALL" ? undefined : v, page: undefined })}
            options={[
              { value: "PENDING", label: "Pending" },
              { value: "APPROVED", label: "Approved" },
              { value: "ISSUED", label: "Issued" },
              { value: "REJECTED", label: "Rejected" },
            ]}
            placeholder="All statuses"
          />
          <Button onClick={() => setRequestOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> Request a letter
          </Button>
        </div>
      </div>

      <DataTable
        columns={columns}
        rows={rows}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={letterRequestRowKey}
        page={page}
        total={data?.total}
        pageSize={15}
        onPageChange={setPage}
        compact
        emptyState={
          statusFilter === "ALL" ? (
            <EmptyState
              icon={FileText}
              className="border-0 bg-transparent"
              title="No letter requests yet"
              description="Request an experience, relieving or proof letter — HR approves and issues it from here."
              action={
                <Button onClick={() => setRequestOpen(true)}>
                  <Plus className="mr-1.5 h-4 w-4" /> Request a letter
                </Button>
              }
            />
          ) : undefined
        }
        emptyTitle="No requests match this filter"
      />

      <RequestLetterDialog
        open={requestOpen}
        onOpenChange={setRequestOpen}
        templates={activeTemplates}
        loading={templatesLoading}
        error={templatesError?.message ?? null}
        onRetry={refetchTemplates}
        submitting={createRequest.isPending}
        onSubmit={(templateId, note) => createRequest.mutate({ templateId, note })}
      />

      <LetterModal request={viewing} open={!!viewing} onOpenChange={(o) => !o && setViewing(null)} tenantName={tenantName} />
    </div>
  );
}
