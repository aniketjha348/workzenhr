"use client";

// Platform tenant detail — lifecycle actions (suspend/activate/delete/restore)
// and per-tenant overview, payments, users and activity tabs.
import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Ban, Boxes, Building2, Globe2, KeyRound, Pencil, RotateCcw, Trash2, Undo2 } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, inr } from "@/shared/utils/format";
import type { PaymentDTO, SubscriptionDTO } from "@/modules/billing/types";
import { paymentRetryHint, useCreateRenewalOrder } from "@/modules/billing/ui/renewal";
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
import { TenantModulesModal } from "./TenantModulesModal";
import { TenantDomainDialog, TenantProfileDialog, TenantResetAdminDialog } from "./TenantOperatorDialogs";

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
  const [profileOpen, setProfileOpen] = useState(false);
  const [domainOpen, setDomainOpen] = useState(false);
  const [resetOpen, setResetOpen] = useState(false);
  const [modulesOpen, setModulesOpen] = useState(false);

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

  const invalidate = useCallback(() => {
    queryClient.invalidateQueries({ queryKey: ["platform", "tenant", tenantId] });
    queryClient.invalidateQueries({ queryKey: ["platform", "tenants"] });
    queryClient.invalidateQueries({ queryKey: ["platform", "dashboard"] });
  }, [queryClient, tenantId]);

  const actionMutation = useMutation({
    mutationFn: (action: string) => api.post<{ tenant: TenantDTO }>(`/api/v1/platform/tenants/${tenantId}/${action}`),
    onSuccess: (_res, action) => {
      const verb = { suspend: "suspended", activate: "activated", restore: "restored", delete: "deleted" }[action] ?? action;
      toast.success(`Workspace ${verb}.`);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Failed-payment recovery creates a fresh server-priced renewal order on the
  // tenant's subscription (the old POST /payments/{id}/retry route is dead).
  // Settlement still happens only after the gateway confirms the payment.
  const renewalOrder = useCreateRenewalOrder();
  const subscriptionId = data?.subscription?.id ?? null;

  // Memoized table inputs are declared BEFORE the error early-return below:
  // hooks cannot sit behind a conditional return (the previous plain consts
  // could). `mutate` is stable across renders, so the columns memo keys
  // only on the primitive renewingPaymentId flag.
  const createRenewalOrder = renewalOrder.mutate;
  const renewingPaymentId = renewalOrder.isPending ? renewalOrder.variables?.paymentId ?? null : null;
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
              loading={renewingPaymentId === p.id}
              disabled={!subscriptionId}
              title={paymentRetryHint(subscriptionId) ?? "Create a fresh renewal order and complete payment in the gateway."}
              onClick={() =>
                subscriptionId &&
                createRenewalOrder(
                  { subscriptionId, paymentId: p.id },
                  { onSuccess: invalidate }
                )
              }
            >
              Retry
            </MutButton>
          ) : null,
      },
    ],
    [renewingPaymentId, createRenewalOrder, canOperate, subscriptionId, invalidate]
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

      {tenant && canOperate && (
        <div className="mb-4 flex flex-wrap items-center gap-2 rounded-lg border bg-card p-3 shadow-xs">
          <span className="mr-1 text-xs font-medium uppercase tracking-wide text-muted-foreground">Operations</span>
          <Button variant="outline" size="sm" onClick={() => setProfileOpen(true)}>
            <Pencil className="mr-1.5 h-4 w-4" /> Edit profile
          </Button>
          <Button variant="outline" size="sm" onClick={() => setDomainOpen(true)}>
            <Globe2 className="mr-1.5 h-4 w-4" /> Custom domain
          </Button>
          <Button variant="outline" size="sm" onClick={() => setResetOpen(true)}>
            <KeyRound className="mr-1.5 h-4 w-4" /> Reset admin
          </Button>
          <Button variant="outline" size="sm" onClick={() => setModulesOpen(true)}>
            <Boxes className="mr-1.5 h-4 w-4" /> Feature access
          </Button>
          <span className="ml-auto flex items-center gap-2 text-xs text-muted-foreground">
            {tenant.customDomain ? (
              <>
                <span className="font-mono">{tenant.customDomain}</span>
                <StatusBadge value={tenant.domainVerified ? "VERIFIED" : "UNVERIFIED"} />
              </>
            ) : (
              "No custom domain"
            )}
          </span>
        </div>
      )}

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

      <TenantProfileDialog
        open={profileOpen}
        onOpenChange={setProfileOpen}
        tenant={tenant ?? null}
        onSaved={invalidate}
      />
      <TenantDomainDialog
        open={domainOpen}
        onOpenChange={setDomainOpen}
        tenant={tenant ?? null}
        onSaved={invalidate}
      />
      <TenantResetAdminDialog
        open={resetOpen}
        onOpenChange={setResetOpen}
        tenant={tenant ?? null}
        users={tenantUsers}
        canSuperAdmin={canSuperAdmin}
      />
      <TenantModulesModal
        tenant={modulesOpen && tenant ? tenant : null}
        canEdit={canOperate}
        onClose={() => {
          setModulesOpen(false);
          invalidate();
        }}
      />
    </>
  );
}
