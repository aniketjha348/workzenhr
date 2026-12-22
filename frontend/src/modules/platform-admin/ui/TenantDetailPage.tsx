"use client";

// Platform tenant detail — lifecycle actions (suspend/activate/delete/restore)
// and per-tenant overview, payments, users and activity tabs.
import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Ban, Building2, RotateCcw, Trash2, Undo2 } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, inr } from "@/shared/utils/format";
import type { PaymentDTO, SubscriptionDTO } from "@/modules/billing/types";
import type { AuditLogDTO, TenantDTO, TenantUserDTO } from "@/modules/platform-admin/types";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { MutButton } from "@/components/shared/MutButton";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import { tenantAddress, useTenantBaseDomain } from "./tenant-address";
import { TenantDetailTabs, periodLabel } from "./TenantDetailTabs";
import { TenantDetailDialogs } from "./TenantDetailDialogs";
import type { TenantLifecycleAction } from "./TenantDetailDialogs";

interface TenantDetailPayload {
  tenant: TenantDTO;
  subscription: SubscriptionDTO | null;
  stats: { employees: number; users: number; attendanceRecords: number; storageBytes: number; lastActivityAt: string | null };
  payments: PaymentDTO[];
  users: { rows: TenantUserDTO[] };
  auditLogs: AuditLogDTO[];
}

const EMPTY_PAYMENTS: PaymentDTO[] = [];
const EMPTY_TENANT_USERS: TenantUserDTO[] = [];

export default function TenantDetailPage({ tenantId }: { tenantId: string }) {
  const queryClient = useQueryClient();
  const [confirmAction, setConfirmAction] = useState<"suspend" | "activate" | "restore" | null>(null);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [deleteInput, setDeleteInput] = useState("");

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "tenant", tenantId],
    queryFn: () => api.get<TenantDetailPayload>(`/api/v1/platform/tenants/${tenantId}`),
  });
  const baseDomain = useTenantBaseDomain();
  // Role gates mirror the backend PlatformTenantController/PaymentController
  // requirements (OPERATIONS: lifecycle suspend/activate + payment retry;
  // SUPER_ADMIN: delete/restore) so SUPPORT never sees a dead 403 button.
  const platformRole = usePlatformSession()?.user.role;
  const canOperate = hasPlatformRank(platformRole, "OPERATIONS");
  const canSuperAdmin = hasPlatformRank(platformRole, "SUPER_ADMIN");

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ["platform", "tenant", tenantId] });
    queryClient.invalidateQueries({ queryKey: ["platform", "tenants"] });
    queryClient.invalidateQueries({ queryKey: ["platform", "dashboard"] });
  };

  const actionMutation = useMutation({
    mutationFn: (action: string) => api.post<{ tenant: TenantDTO }>(`/api/v1/platform/tenants/${tenantId}/${action}`),
    onSuccess: (_res, action) => {
      const verb = { suspend: "suspended", activate: "activated", restore: "restored", delete: "deleted" }[action] ?? action;
      toast.success(`Workspace ${verb}.`);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const retryMutation = useMutation({
    mutationFn: (paymentId: string) => api.post<{ payment: PaymentDTO }>(`/api/v1/platform/payments/${paymentId}/retry`),
    onSuccess: (res) => {
      toast.success(`Invoice ${res.payment.invoiceNumber} retried — now ${res.payment.status}.`);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Memoized table inputs are declared BEFORE the error early-return below:
  // hooks cannot sit behind a conditional return (the previous plain consts
  // could). `mutate` is stable across renders, so the columns memo keys
  // only on the primitive retryingId flag.
  const retryMutate = retryMutation.mutate;
  const retryingId = retryMutation.isPending ? retryMutation.variables : null;
  const payments = data?.payments ?? EMPTY_PAYMENTS;
  const tenantUsers = data?.users.rows ?? EMPTY_TENANT_USERS;

  const paymentColumns = useMemo<Column<PaymentDTO>[]>(
    () => [
      { key: "invoiceNumber", header: "Invoice", render: (p) => <span className="font-mono text-xs">{p.invoiceNumber}</span> },
      { key: "amount", header: "Amount", render: (p) => <span className="tabular-nums">{inr(p.amount)}</span> },
      { key: "period", header: "Period", render: (p) => periodLabel(p.periodMonth, p.periodYear) },
      { key: "method", header: "Method", render: (p) => p.method },
      { key: "status", header: "Status", render: (p) => <StatusBadge value={p.status} /> },
      { key: "paidAt", header: "Paid on", render: (p) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(p.paidAt)}</span> },
      {
        key: "actions",
        header: "",
        render: (p) =>
          p.status === "FAILED" && canOperate ? (
            <MutButton
              variant="outline"
              size="sm"
              loading={retryingId === p.id}
              onClick={() => retryMutate(p.id)}
            >
              Retry
            </MutButton>
          ) : null,
      },
    ],
    [retryingId, retryMutate, canOperate]
  );
  const paymentPreviewColumns = useMemo(
    () => paymentColumns.filter((c) => c.key !== "actions"),
    [paymentColumns]
  );
  const previewPayments = useMemo(() => payments.slice(0, 5), [payments]);

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  if (error) {
    return (
      <>
        <PageHeader icon={Building2} animate title="Organization" backTo="/admin/tenants" />
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      </>
    );
  }

  const tenant = data?.tenant;
  const stats = data?.stats;
  const subscription = data?.subscription;

  const actionButtons = tenant ? (
    <>
      {tenant.status === "ACTIVE" && canOperate && (
        <Button variant="outline" onClick={() => setConfirmAction("suspend")}>
          <Ban className="mr-1.5 h-4 w-4" /> Suspend
        </Button>
      )}
      {tenant.status === "SUSPENDED" && canOperate && (
        <Button variant="outline" onClick={() => setConfirmAction("activate")}>
          <RotateCcw className="mr-1.5 h-4 w-4" /> Activate
        </Button>
      )}
      {tenant.status === "DELETED" && canSuperAdmin && (
        <Button variant="outline" onClick={() => setConfirmAction("restore")}>
          <Undo2 className="mr-1.5 h-4 w-4" /> Restore
        </Button>
      )}
      {tenant.status !== "DELETED" && canSuperAdmin && (
        <Button variant="destructive" onClick={() => { setDeleteInput(""); setDeleteOpen(true); }}>
          <Trash2 className="mr-1.5 h-4 w-4" /> Delete
        </Button>
      )}
    </>
  ) : null;

  const handleConfirmAction = async () => {
    if (confirmAction) await actionMutation.mutateAsync(confirmAction);
  };
  const handleConfirmActionChange = (action: TenantLifecycleAction | null) => setConfirmAction(action);
  const handleDeleteWorkspace = () =>
    actionMutation.mutate("delete", { onSuccess: () => setDeleteOpen(false) });

  return (
    <>
      <PageHeader
        icon={Building2}
        title={tenant?.name ?? "Organization"}
        description={tenant ? `${tenantAddress(tenant.slug, baseDomain)} · Owner ${tenant.ownerName} (${tenant.ownerEmail})` : undefined}
        backTo="/admin/tenants"
        actions={actionButtons}
      />

      {isLoading || !tenant || !stats ? (
        <>
          <KpiSkeleton count={4} />
          <div className="h-64 animate-pulse rounded-lg border bg-card" />
        </>
      ) : (
        <TenantDetailTabs
          tenant={tenant}
          stats={stats}
          subscription={subscription ?? null}
          payments={payments}
          tenantUsers={tenantUsers}
          auditLogs={data?.auditLogs ?? []}
          paymentColumns={paymentColumns}
          paymentPreviewColumns={paymentPreviewColumns}
          previewPayments={previewPayments}
          baseDomain={baseDomain}
        />
      )}

      <TenantDetailDialogs
        confirmAction={confirmAction}
        onConfirmActionChange={handleConfirmActionChange}
        onConfirmAction={handleConfirmAction}
        tenant={tenant}
        deleteOpen={deleteOpen}
        onDeleteOpenChange={setDeleteOpen}
        deleteInput={deleteInput}
        onDeleteInputChange={setDeleteInput}
        actionPending={actionMutation.isPending}
        onDelete={handleDeleteWorkspace}
      />
    </>
  );
}
