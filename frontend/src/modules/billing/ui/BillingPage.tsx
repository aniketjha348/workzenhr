"use client";

// Platform billing — payment KPIs, invoice directory with retry for failed
// charges (console driver only; production retries refuse until a verified
// gateway path exists), and a printable invoice view per payment.
import { useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { format } from "date-fns";
import { AlertTriangle, CheckCircle2, Clock } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, inr } from "@/shared/utils/format";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { PaymentDTO } from "@/modules/billing/types";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { MutButton } from "@/components/shared/MutButton";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatCard } from "@/components/shared/StatCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { InvoiceDialog, periodLabel } from "./InvoiceDialog";

const PAGE_SIZE = 15;

const STATUS_OPTIONS = [
  { value: "PAID", label: "Paid" },
  { value: "FAILED", label: "Failed" },
  { value: "PENDING", label: "Pending" },
  { value: "REFUNDED", label: "Refunded" },
];

const EMPTY_PAYMENTS: PaymentDTO[] = [];

function paymentRowKey(p: PaymentDTO) {
  return p.id;
}

export default function BillingPage() {
  const queryClient = useQueryClient();
  const [searchInput, setSearchInput] = useState("");
  // Pattern A (deferred server search): the settled/deferred value drives
  // the query; the page reset below fires once per settled change (employees.tsx
  // precedent). No render-phase navigate — that would setState the Router
  // mid-render; the effect + ref guard preserves a cold-loaded ?page=.
  const deferredSearch = useDeferredValue(searchInput.trim());
  const prevDeferredSearchRef = useRef(deferredSearch);
  // URL-backed list state (defaults stripped from the URL): ?status=&page=
  const route = useRoute();
  const [status] = useUrlString("status", "ALL");
  const [pageParam, setPageUrl] = useUrlInt("page", 1);
  const page = Math.max(1, pageParam);
  const [invoiceId, setInvoiceId] = useState<string | null>(null);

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

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "payments", { search: deferredSearch, status, page }],
    queryFn: ({ signal }) => api.get<ListResponse<PaymentDTO>>(`/api/v1/platform/payments?${params.toString()}`, signal),
    placeholderData: keepPreviousData,
  });

  // Unfiltered fetch for KPI derivation (collected / failed / pending counts).
  const now = new Date();
  const { data: kpiData, error: kpiError, refetch: refetchKpis } = useQuery({
    queryKey: ["platform", "payments", "kpis"],
    queryFn: () => api.get<ListResponse<PaymentDTO>>("/api/v1/platform/payments?pageSize=100"),
  });

  const retryMutation = useMutation({
    mutationFn: (id: string) => api.post<{ payment: PaymentDTO }>(`/api/v1/platform/payments/${id}/retry`),
    onSuccess: (res) => {
      toast.success(`Invoice ${res.payment.invoiceNumber} retried — now ${res.payment.status}.`);
      queryClient.invalidateQueries({ queryKey: ["platform", "payments"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const retryingId = retryMutation.isPending ? retryMutation.variables : null;

  const collectedThisMonth = (kpiData?.rows ?? [])
    .filter((p) => p.status === "PAID" && p.paidAt && new Date(p.paidAt).getFullYear() === now.getFullYear() && new Date(p.paidAt).getMonth() === now.getMonth())
    .reduce((sum, p) => sum + p.amount, 0);
  const failedCount = (kpiData?.rows ?? []).filter((p) => p.status === "FAILED").length;
  const pendingCount = (kpiData?.rows ?? []).filter((p) => p.status === "PENDING").length;

  // `mutate` is stable across renders (TanStack Query), so extracting it
  // keeps the columns memo keyed only on the primitive retryingId flag.
  const retryMutate = retryMutation.mutate;
  const columns = useMemo<Column<PaymentDTO>[]>(
    () => [
      { key: "invoiceNumber", header: "Invoice", render: (p) => <span className="font-mono text-xs">{p.invoiceNumber}</span> },
      { key: "tenantName", header: "Organization", render: (p) => <span className="font-medium">{p.tenantName}</span> },
      { key: "amount", header: "Amount", render: (p) => <span className="tabular-nums">{inr(p.amount)}</span>, className: "tabular-nums" },
      { key: "period", header: "Period", render: (p) => periodLabel(p.periodMonth, p.periodYear) },
      { key: "method", header: "Method", render: (p) => p.method },
      { key: "provider", header: "Provider", render: (p) => <span className="text-muted-foreground">{p.provider}</span> },
      { key: "status", header: "Status", render: (p) => <StatusBadge value={p.status} /> },
      { key: "paidAt", header: "Paid on", render: (p) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(p.paidAt)}</span> },
      {
        key: "actions",
        header: "",
        render: (p) =>
          p.status === "FAILED" ? (
            <MutButton variant="outline" size="sm" loading={retryingId === p.id} onClick={() => retryMutate(p.id)}>
              Retry
            </MutButton>
          ) : null,
        className: "text-right",
      },
    ],
    [retryingId, retryMutate]
  );

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);
  const handleRowClick = useCallback((p: PaymentDTO) => {
    setInvoiceId(p.id);
  }, []);
  const handleInvoiceClose = useCallback(() => {
    setInvoiceId(null);
  }, []);
  const handleInvoiceRetry = useCallback(
    (id: string) => {
      retryMutate(id);
    },
    [retryMutate]
  );

  return (
    <>
      <PageHeader
        title="Billing & invoices"
        description="Every recorded payment and invoice, with retry and printable views."
      />

      {kpiError ? (
        <InlineErrorMessage message={kpiError.message} error={kpiError} onRetry={refetchKpis} />
      ) : !kpiData ? (
        <KpiSkeleton count={3} />
      ) : (
        <div className="grid gap-4 sm:grid-cols-3">
          <StatCard label="Collected this month" value={inr(collectedThisMonth, { compact: true })} hint={`${format(now, "MMMM yyyy")} paid invoices`} icon={CheckCircle2} iconClassName="text-success" />
          <StatCard label="Failed" value={failedCount} hint="Charges needing retry" icon={AlertTriangle} iconClassName="text-danger" />
          <StatCard label="Pending" value={pendingCount} hint="Awaiting confirmation" icon={Clock} iconClassName="text-warning" />
        </div>
      )}

      <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
        <div className="space-y-1.5">
          <Label htmlFor="billing-search" className="text-xs text-muted-foreground">Search</Label>
          <Input id="billing-search"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="Organization name or slug"
            autoCapitalize="none"
            autoCorrect="off"
            spellCheck={false}
            className="h-9 w-full bg-card sm:w-72"
          />
        </div>
        <FilterSelect label="Status" value={status} onChange={(v) => applyFilter({ status: v === "ALL" ? undefined : v, page: undefined })} options={STATUS_OPTIONS} />
      </div>

      {error ? (
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable<PaymentDTO>
          columns={columns}
          rows={data?.rows ?? EMPTY_PAYMENTS}
          loading={isLoading}
          rowKey={paymentRowKey}
          onRowClick={handleRowClick}
          page={page}
          total={data?.total}
          pageSize={PAGE_SIZE}
          onPageChange={setPageUrl}
          emptyTitle="No payments found"
          emptyDescription="Try a different status or search term."
        />
      )}

      <InvoiceDialog
        paymentId={invoiceId}
        onClose={handleInvoiceClose}
        onRetry={handleInvoiceRetry}
        retrying={!!retryingId}
      />
    </>
  );
}
