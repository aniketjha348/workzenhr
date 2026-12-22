"use client";

// Printable invoice dialog — letterhead, billed-to block, line items and
// status stamp for a single payment, with retry for failed charges.
import { BASE_DOMAIN } from "@/config/base-domain";
import { useQuery } from "@tanstack/react-query";
import { Printer, RotateCcw } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, inr } from "@/shared/utils/format";
import type { PaymentDTO, PlanDTO, SubscriptionDTO } from "@/modules/billing/types";
import { LogoMark } from "@/components/shared/Logo";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import { MutButton } from "@/components/shared/MutButton";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";
import { paymentRetryHint } from "./renewal";

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

export function periodLabel(month: number, year: number): string {
  return `${MONTHS[month - 1] ?? month} ${year}`;
}

interface InvoicePayload {
  payment: PaymentDTO;
  tenant: { name: string; slug: string; logoText: string | null; brandColor: string } | null;
  subscription: SubscriptionDTO | null;
  plan: PlanDTO | null;
}

// ---------- Printable invoice dialog ----------

export function InvoiceDialog({
  paymentId,
  onClose,
  onRetry,
  retrying,
}: {
  paymentId: string | null;
  onClose: () => void;
  onRetry: (subscriptionId: string) => void;
  retrying: boolean;
}) {
  const session = usePlatformSession();
  const canRetry = hasPlatformRank(session?.user.role, "OPERATIONS");
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "payment", paymentId],
    queryFn: () => api.get<InvoicePayload>(`/api/v1/platform/payments/${paymentId}`),
    enabled: !!paymentId,
  });

  const payment = data?.payment;
  const retrySubscriptionId = data?.subscription?.id ?? null;
  const handleRetry = () => void refetch();
  const stampClassName =
    payment?.status === "PAID"
      ? "border-success/40 text-success"
      : payment?.status === "FAILED"
        ? "border-danger/40 text-danger"
        : payment?.status === "PENDING"
          ? "border-warning/40 text-warning-foreground dark:text-warning"
          : "border-border text-muted-foreground";

  return (
    <Dialog open={!!paymentId} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-w-2xl rounded-lg">
        <div className="no-print">
          <DialogHeader>
            <DialogTitle>Invoice {payment?.invoiceNumber ?? ""}</DialogTitle>
            <DialogDescription>Review, retry or print this invoice.</DialogDescription>
          </DialogHeader>
        </div>

        {isLoading ? (
          <div className="space-y-3">
            <Skeleton className="h-8 w-40" />
            <Skeleton className="h-4 w-64" />
            <Skeleton className="h-40 w-full" />
          </div>
        ) : error ? (
          <InlineErrorMessage message={error.message} error={error} onRetry={handleRetry} />
        ) : !payment ? (
          <InlineErrorMessage message="Invoice details are unavailable." onRetry={handleRetry} />
        ) : (
          <div className="print-root rounded-lg border border-border bg-card p-6 text-card-foreground">
            {/* Letterhead */}
            <div className="flex items-start justify-between border-b border-border pb-4">
              <div className="flex items-center gap-2.5">
                <LogoMark className="h-9 w-9" />
                <div>
                  <p className="text-base font-semibold leading-tight">WorkZen HR</p>
                  <p className="text-xs text-muted-foreground">Platform Billing · {BASE_DOMAIN}</p>
                </div>
              </div>
              <div className="text-right">
                <p className="font-mono text-sm font-semibold">{payment.invoiceNumber}</p>
                <p className="text-xs text-muted-foreground">Issued {fmtDate(payment.createdAt)}</p>
                {payment.paidAt && <p className="text-xs text-muted-foreground">Paid {fmtDate(payment.paidAt)}</p>}
              </div>
            </div>

            {/* Bill to */}
            <div className="grid gap-4 border-b border-border py-4 sm:grid-cols-2">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Billed to</p>
                <p className="mt-1 text-sm font-medium">{data.tenant?.name ?? payment.tenantName}</p>
                <p className="text-xs text-muted-foreground">{payment.tenantSlug}.{BASE_DOMAIN}</p>
              </div>
              <div className="sm:text-right">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Billing period</p>
                <p className="mt-1 text-sm font-medium">{periodLabel(payment.periodMonth, payment.periodYear)}</p>
                <p className="text-xs text-muted-foreground">
                  {payment.method} · {payment.provider}
                  {payment.providerRef ? ` · ${payment.providerRef}` : ""}
                </p>
              </div>
            </div>

            {/* Line items */}
            <div className="overflow-x-auto">
              <table aria-label="Invoice line items" className="w-full py-2 text-sm">
              <thead>
                <tr className="border-b border-border text-left text-xs uppercase tracking-wide text-muted-foreground">
                  <th scope="col" className="py-2 font-semibold">Description</th>
                  <th scope="col" className="py-2 text-right font-semibold">Amount</th>
                </tr>
              </thead>
              <tbody>
                <tr className="border-b border-border">
                  <td className="py-3">
                    <p className="font-medium">
                      {data.plan?.name ?? payment.planName ?? "Subscription"} plan subscription
                    </p>
                    <p className="text-xs text-muted-foreground">
                      {payment.seats ?? data.subscription?.seats ?? "—"} seats · {periodLabel(payment.periodMonth, payment.periodYear)} ·{" "}
                      {data.subscription?.billingCycle === "YEARLY" ? "Yearly" : "Monthly"} billing
                    </p>
                  </td>
                  <td className="py-3 text-right tabular-nums">{inr(payment.amount)}</td>
                </tr>
                <tr>
                  <td className="py-3 text-right font-semibold">Total</td>
                  <td className="py-3 text-right text-base font-semibold tabular-nums">{inr(payment.amount)}</td>
                </tr>
              </tbody>
            </table>
            </div>

            {payment.failureReason && (
              <p className="mt-2 rounded-md border border-danger/25 bg-danger-subtle px-3 py-2 text-xs text-danger">
                Failure reason: {payment.failureReason}
              </p>
            )}

            {/* Status stamp */}
            <div className="flex items-center justify-between border-t border-border pt-4">
              <p className="text-xs text-muted-foreground">This is a system-generated invoice.</p>
              <span className={`inline-block -rotate-3 rounded-md border-[3px] px-3 py-1 text-sm font-bold uppercase tracking-widest ${stampClassName}`}>
                {payment.status}
              </span>
            </div>
          </div>
        )}

        <div className="no-print flex flex-wrap items-center justify-end gap-2">
          {payment?.status === "FAILED" && canRetry && (
            retrySubscriptionId ? (
              <MutButton
                variant="outline"
                loading={retrying}
                onClick={() => onRetry(retrySubscriptionId)}
              >
                <RotateCcw className="mr-1.5 h-4 w-4" /> Retry renewal
              </MutButton>
            ) : (
              <span className="text-xs text-muted-foreground">{paymentRetryHint(null)}</span>
            )
          )}
          <Button onClick={() => window.print()} disabled={!payment}>
            <Printer className="mr-1.5 h-4 w-4" /> Print / PDF
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  );
}
