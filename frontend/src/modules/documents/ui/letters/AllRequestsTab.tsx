"use client";

// ---------- "All requests" tab (letters:manage) ----------

import { useCallback, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, FileSignature, FileText, Stamp, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { LetterRequestDTO } from "@/modules/documents/types";
import type { ListResponse } from "@/shared/types/common.types";
import { fmtDate } from "@/shared/utils/format";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { LetterKindBadge } from "./LetterKindBadge";
import { LetterModal } from "./LetterModal";
import { ActionDialog } from "./ActionDialog";
import { SignatureDialog } from "../SignatureDialog";
import { signatureStatusLabel } from "../document-lifecycle";
import { EMPTY_LETTER_ROWS, letterRequestRowKey, type LetterAction } from "./letter-request-shared";

export function AllRequestsTab() {
  const qc = useQueryClient();
  const session = useTenantSession();
  const tenantName = session?.tenant.name ?? "Your company";

  // URL-backed (URL Batch 2): same shared status/page params as MyRequestsTab.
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
  const [action, setAction] = useState<{ act: LetterAction; request: LetterRequestDTO } | null>(null);
  const [viewing, setViewing] = useState<LetterRequestDTO | null>(null);
  const [signing, setSigning] = useState<LetterRequestDTO | null>(null);

  const params = new URLSearchParams({ scope: "all", page: String(page), pageSize: "15" });
  if (statusFilter !== "ALL") params.set("status", statusFilter);

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["letters", "requests", "all", statusFilter, page],
    queryFn: () => api.get<ListResponse<LetterRequestDTO>>(`/api/v1/tenant/letters/requests?${params.toString()}`),
    placeholderData: keepPreviousData,
  });
  const rows = useMemo(() => data?.rows ?? EMPTY_LETTER_ROWS, [data]);
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  // approve/reject: PENDING only · issue: APPROVED, or PENDING for
  // direct-issue templates (serial + rendered body assigned server-side).
  const act = useMutation({
    mutationFn: ({ id, act, reviewNote }: { id: string; act: LetterAction; reviewNote?: string }) =>
      api.patch<{ request: LetterRequestDTO }>(`/api/v1/tenant/letters/requests/${id}`, { action: act, reviewNote }),
    onSuccess: (res, vars) => {
      if (vars.act === "approve") toast.success("Request approved — issue the letter when ready.");
      else if (vars.act === "reject") toast.success("Request rejected.");
      else toast.success(`Letter issued — ${res.request.serialNumber ?? "serial assigned"}.`);
      setAction(null);
      qc.invalidateQueries({ queryKey: ["letters"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = useMemo<Column<LetterRequestDTO>[]>(() => [
    {
      key: "employee",
      header: "Employee",
      render: (r) => (
        <div className="flex items-center gap-2.5">
          <UserAvatar name={r.employeeName} className="h-7 w-7" />
          <div className="min-w-0">
            <p className="truncate font-medium">{r.employeeName}</p>
            <p className="text-xs text-muted-foreground">{r.employeeCode}</p>
          </div>
        </div>
      ),
    },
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
    { key: "createdAt", header: "Requested", render: (r) => <span className="whitespace-nowrap">{fmtDate(r.createdAt)}</span> },
    {
      key: "note",
      header: "Employee note",
      render: (r) =>
        r.note ? (
          <span className="line-clamp-1 max-w-44 text-muted-foreground" title={r.note}>
            {r.note}
          </span>
        ) : (
          <span className="text-muted-foreground">—</span>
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
      key: "actions",
      header: "",
      className: "w-56 text-right",
      render: (r) => (
        <div className="flex flex-wrap justify-end gap-1.5">
          {r.status === "PENDING" && (
            <>
              <Button size="sm" onClick={() => setAction({ act: "approve", request: r })}>
                <Check className="mr-1 h-3.5 w-3.5" /> Approve
              </Button>
              <Button
                size="sm"
                variant="outline"
                className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                onClick={() => setAction({ act: "reject", request: r })}
              >
                <X className="mr-1 h-3.5 w-3.5" /> Reject
              </Button>
            </>
          )}
          {(r.status === "APPROVED" || (r.status === "PENDING" && r.requiresApproval === false)) && (
            <Button size="sm" variant="outline" onClick={() => setAction({ act: "issue", request: r })}>
              <Stamp className="mr-1 h-3.5 w-3.5" /> Issue
            </Button>
          )}
          {r.status === "ISSUED" && (
            <>
              <Button size="sm" variant="outline" onClick={() => setViewing(r)}>
                <FileText className="mr-1 h-3.5 w-3.5" /> View letter
              </Button>
              <Button size="sm" variant="outline" onClick={() => setSigning(r)}>
                <FileSignature className="mr-1 h-3.5 w-3.5" /> Signature
              </Button>
            </>
          )}
          {r.status === "REJECTED" && <span className="text-muted-foreground">—</span>}
        </div>
      ),
    },
  ], [setAction, setViewing]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <p className="pb-2 text-sm text-muted-foreground">
          {data ? `${data.total} request${data.total === 1 ? "" : "s"} across the workspace` : "Loading requests…"}
        </p>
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
        emptyTitle="No letter requests match this filter"
        emptyDescription="Employee letter requests from across the workspace appear here."
      />

      <ActionDialog
        state={action}
        loading={act.isPending}
        onClose={() => setAction(null)}
        onConfirm={(actName, request, reviewNote) => act.mutate({ id: request.id, act: actName, reviewNote })}
      />

      <LetterModal request={viewing} open={!!viewing} onOpenChange={(o) => !o && setViewing(null)} tenantName={tenantName} />

      <SignatureDialog
        open={!!signing}
        onOpenChange={(o) => !o && setSigning(null)}
        subjectType="LETTER_REQUEST"
        subjectId={signing?.id ?? ""}
        subjectTitle={signing?.templateName ?? "Letter"}
        canManage
      />
    </div>
  );
}
