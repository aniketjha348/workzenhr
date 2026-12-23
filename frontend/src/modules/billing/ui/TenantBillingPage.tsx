"use client";

// Tenant self-serve billing (/app/billing): current plan, live quotes, plan
// change through the hosted gateway handoff, cancel/resume and invoices.
// Every amount shown here comes from the server; this page never prices.
import { useMemo, useState } from "react";
import { AlertTriangle, CheckCircle2, CreditCard, Users } from "lucide-react";
import { useRoute } from "@/components/layout/router.client";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatCard } from "@/components/shared/StatCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { fmtDate, inr } from "@/shared/utils/format";
import type { PaymentDTO, TenantBillingPlanDTO } from "@/modules/billing/types";
import {
  readCheckoutReturn,
  useCancelTenantPlan,
  useChangeTenantPlan,
  useConfirmTenantPayment,
  useResumeTenantPlan,
  useTenantBillingInvoices,
  useTenantBillingPlans,
  useTenantBillingQuote,
  useTenantBillingSummary,
} from "./tenant-billing";

const PAGE_SIZE = 10;

function isFreePlan(entry: TenantBillingPlanDTO | undefined): boolean {
  const plan = entry?.plan;
  if (!plan) return false;
  return (plan.perSeatMonthlyPaise ?? 1) <= 0
    && (plan.perSeatYearlyPaise ?? 1) <= 0
    && plan.priceMonthly <= 0;
}

export default function TenantBillingPage() {
  const route = useRoute();
  const summaryQuery = useTenantBillingSummary();
  const plansQuery = useTenantBillingPlans();
  const [page, setPage] = useState(1);
  const invoicesQuery = useTenantBillingInvoices(page, PAGE_SIZE);

  const summary = summaryQuery.data;
  const plans = useMemo(() => plansQuery.data ?? [], [plansQuery.data]);
  const currentPlanEntry = useMemo(
    () => plans.find((entry) => entry.plan.id === summary?.planId),
    [plans, summary?.planId],
  );
  const freePlan = isFreePlan(currentPlanEntry);

  const [seatInput, setSeatInput] = useState<string | null>(null);
  const [cycle, setCycle] = useState<"MONTHLY" | "YEARLY" | null>(null);
  const seats = Math.max(1, Number(seatInput ?? summary?.seats ?? 1) || 1);
  const billingCycle = cycle ?? (summary?.billingCycle === "YEARLY" ? "YEARLY" : "MONTHLY");

  const [selected, setSelected] = useState<TenantBillingPlanDTO | null>(null);
  const [cancelOpen, setCancelOpen] = useState(false);
  const [confirmed, setConfirmed] = useState(false);
  const callback = readCheckoutReturn(route.query);

  const quoteQuery = useTenantBillingQuote(
    selected?.plan.key ?? null, seats, billingCycle);
  const change = useChangeTenantPlan(() => setSelected(null));
  const cancel = useCancelTenantPlan();
  const resume = useResumeTenantPlan();
  const confirm = useConfirmTenantPayment(() => setConfirmed(true));

  const invoiceColumns = useMemo<Column<PaymentDTO>[]>(
    () => [
      {
        key: "invoiceNumber",
        header: "Invoice",
        render: (p) => <span className="font-mono text-xs">{p.invoiceNumber}</span>,
      },
      {
        key: "amount",
        header: "Amount",
        render: (p) => <span className="tabular-nums">{inr(p.amount)}</span>,
      },
      { key: "status", header: "Status", render: (p) => <StatusBadge value={p.status} /> },
      {
        key: "createdAt",
        header: "Date",
        render: (p) => (
          <span className="whitespace-nowrap text-muted-foreground">{fmtDate(p.createdAt)}</span>
        ),
      },
    ],
    [],
  );

  return (
    <>
      <PageHeader
        icon={CreditCard}
        title="Billing"
        description="Your plan, seats, invoices and payment settings."
      />

      {summaryQuery.error ? (
        <InlineErrorMessage
          message={summaryQuery.error.message}
          error={summaryQuery.error}
          onRetry={() => void summaryQuery.refetch()}
        />
      ) : !summary ? (
        <KpiSkeleton count={3} />
      ) : (
        <div className="grid gap-4 sm:grid-cols-3">
          <StatCard
            label="Current plan"
            value={summary.planName ?? "Free"}
            hint={<StatusBadge value={summary.status} />}
            icon={CreditCard}
          />
          <StatCard
            label="Seats in use"
            value={summary.seatLimit != null
              ? `${summary.activeEmployees} of ${summary.seatLimit} seats used`
              : `${summary.activeEmployees} active employees`}
            hint={summary.remainingSeats != null
              ? `${summary.remainingSeats} seat(s) left`
              : "No seat limit on this plan"}
            icon={Users}
          />
          <StatCard
            label="Current period ends"
            value={fmtDate(summary.currentPeriodEnd)}
            hint={summary.trialEndsAt
              ? `Trial ends ${fmtDate(summary.trialEndsAt)}`
              : `${summary.billingCycle.toLowerCase()} billing`}
            icon={CheckCircle2}
          />
        </div>
      )}

      {summary?.assignmentSource ? (
        <div className="rounded-lg border border-info/30 bg-info-subtle px-4 py-3 text-sm text-info-foreground">
          This plan was assigned by an operator ({summary.assignmentSource.toLowerCase()}).
          It is not a paid invoice.
        </div>
      ) : null}

      {summary?.cancelAtPeriodEnd ? (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-warning/30 bg-warning-subtle px-4 py-3 text-sm text-warning-foreground">
          <span>
            Your plan ends on {fmtDate(summary.currentPeriodEnd)} and moves to the free
            Starter plan. Your data stays.
          </span>
          <Button size="sm" variant="outline" onClick={() => resume.mutate()}
            disabled={resume.isPending}>
            Resume plan
          </Button>
        </div>
      ) : null}

      {summary?.scheduledPlanKey ? (
        <div className="rounded-lg border border-border bg-muted/40 px-4 py-3 text-sm text-muted-foreground">
          Scheduled change: at the end of this period your workspace moves to the
          {" "}{summary.scheduledPlanKey} plan
          {summary.scheduledSeats != null ? ` with ${summary.scheduledSeats} seat(s)` : ""}.
        </div>
      ) : null}

      {summary && !summary.gatewayConfigured ? (
        <div className="flex items-start gap-2 rounded-lg border border-warning/30 bg-warning-subtle px-4 py-3 text-sm text-warning-foreground">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          Online payments are not configured for this workspace. Contact support to
          upgrade.
        </div>
      ) : null}

      {callback && !confirmed ? (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-info/30 bg-info-subtle px-4 py-3 text-sm text-info-foreground">
          <span>Payment returned from Razorpay. Confirm it to apply your new plan.</span>
          <Button size="sm" onClick={() => confirm.mutate(callback)}
            disabled={confirm.isPending}>
            Confirm payment
          </Button>
        </div>
      ) : null}

      <section className="space-y-3">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold">Plans</h2>
            <p className="text-xs text-muted-foreground">
              Prices are calculated on the server for your workspace.
            </p>
          </div>
          <div className="flex flex-wrap items-end gap-3">
            <div className="space-y-1">
              <span className="text-xs text-muted-foreground">Billing cycle</span>
              <div role="group" aria-label="Billing cycle" className="flex gap-1">
                <Button size="sm" variant={billingCycle === "MONTHLY" ? "default" : "outline"}
                  onClick={() => setCycle("MONTHLY")}>
                  Monthly
                </Button>
                <Button size="sm" variant={billingCycle === "YEARLY" ? "default" : "outline"}
                  onClick={() => setCycle("YEARLY")}>
                  Yearly
                </Button>
              </div>
            </div>
            <div className="space-y-1">
              <Label htmlFor="billing-seats" className="text-xs text-muted-foreground">
                Seats
              </Label>
              <Input id="billing-seats" type="number" min={1} className="h-8 w-24"
                value={seatInput ?? String(summary?.seats ?? 1)}
                onChange={(event) => setSeatInput(event.target.value)} />
            </div>
          </div>
        </div>

        {plansQuery.error ? (
          <InlineErrorMessage message={plansQuery.error.message} error={plansQuery.error}
            onRetry={() => void plansQuery.refetch()} />
        ) : plans.length === 0 ? (
          <KpiSkeleton count={4} />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {plans.map((entry) => {
              const current = entry.plan.id === summary?.planId;
              const label = entry.quote.downgrade
                ? `Switch to ${entry.plan.name}` : `Upgrade to ${entry.plan.name}`;
              return (
                <div key={entry.plan.id}
                  className="flex flex-col rounded-lg border bg-card p-4 shadow-xs">
                  <div className="flex items-start justify-between gap-2">
                    <p className="font-semibold">{entry.plan.name}</p>
                    {entry.plan.isPopular ? (
                      <span className="rounded-full bg-primary/10 px-2 py-0.5 text-2xs font-medium text-primary-strong">
                        Popular
                      </span>
                    ) : null}
                  </div>
                  <p className="mt-0.5 min-h-8 text-xs text-muted-foreground">
                    {entry.plan.description}
                  </p>
                  <p className="mt-2 text-lg font-semibold tabular-nums">
                    {entry.quote.listAmountPaise <= 0
                      ? "Free"
                      : `${inr(entry.quote.listAmountPaise / 100)}/${entry.quote.billingCycle === "YEARLY" ? "yr" : "mo"}`}
                  </p>
                  <p className="text-2xs text-muted-foreground">
                    Up to {entry.plan.maxEmployees} employees · {entry.plan.maxSeats} seats
                  </p>
                  {entry.quote.blockedReason ? (
                    <p className="mt-1 text-2xs text-warning-foreground">
                      {entry.quote.blockedReason}
                    </p>
                  ) : null}
                  <Button size="sm" className="mt-3 w-full"
                    variant={current ? "outline" : "default"}
                    aria-label={label}
                    disabled={current || Boolean(entry.quote.blockedReason)}
                    onClick={() => setSelected(entry)}>
                    {current ? "Current plan" : entry.quote.downgrade ? "Switch plan" : "Upgrade"}
                  </Button>
                </div>
              );
            })}
          </div>
        )}

        {summary && !freePlan && !summary.cancelAtPeriodEnd ? (
          <Button variant="outline" size="sm" onClick={() => setCancelOpen(true)}>
            Cancel plan
          </Button>
        ) : null}
      </section>

      <section className="space-y-3">
        <h2 className="text-sm font-semibold">Invoices</h2>
        {invoicesQuery.error ? (
          <InlineErrorMessage message={invoicesQuery.error.message} error={invoicesQuery.error}
            onRetry={() => void invoicesQuery.refetch()} />
        ) : (
          <DataTable<PaymentDTO>
            columns={invoiceColumns}
            rows={invoicesQuery.data?.rows ?? []}
            loading={invoicesQuery.isLoading}
            rowKey={(p) => p.id}
            page={page}
            total={invoicesQuery.data?.total}
            pageSize={PAGE_SIZE}
            onPageChange={setPage}
            emptyTitle="No invoices yet"
            emptyDescription="Invoices appear here after a payment."
          />
        )}
      </section>

      <Dialog open={selected !== null}
        onOpenChange={(open) => { if (!open) setSelected(null); }}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Change to {selected?.plan.name}</DialogTitle>
            <DialogDescription>
              {seats} seat(s), billed {billingCycle.toLowerCase()}. The server calculates
              the final amount.
            </DialogDescription>
          </DialogHeader>
          {quoteQuery.isLoading ? (
            <p className="text-sm text-muted-foreground">Calculating…</p>
          ) : quoteQuery.error ? (
            <InlineErrorMessage message={quoteQuery.error.message} error={quoteQuery.error} />
          ) : quoteQuery.data ? (
            <dl className="space-y-2 text-sm">
              <div className="flex justify-between gap-4">
                <dt className="text-muted-foreground">Plan price</dt>
                <dd className="tabular-nums">{inr(quoteQuery.data.listAmountPaise / 100)}</dd>
              </div>
              <div className="flex justify-between gap-4">
                <dt className="text-muted-foreground">Credit for unused time</dt>
                <dd className="tabular-nums">- {inr(quoteQuery.data.creditPaise / 100)}</dd>
              </div>
              <div className="flex justify-between gap-4 border-t pt-2 font-semibold">
                <dt>Due now</dt>
                <dd className="tabular-nums">{inr(quoteQuery.data.duePaise / 100)}</dd>
              </div>
              {quoteQuery.data.downgrade ? (
                <p className="text-xs text-muted-foreground">
                  Downgrades take effect at the end of your current period.
                </p>
              ) : null}
              {quoteQuery.data.blockedReason ? (
                <p className="text-xs text-danger">{quoteQuery.data.blockedReason}</p>
              ) : null}
            </dl>
          ) : null}
          <DialogFooter>
            <Button variant="outline" onClick={() => setSelected(null)}>Close</Button>
            <Button
              disabled={!quoteQuery.data || Boolean(quoteQuery.data.blockedReason)
                || change.isPending}
              onClick={() => {
                if (!selected) return;
                change.mutate({
                  planKey: selected.plan.key,
                  seats,
                  billingCycle,
                });
              }}>
              {quoteQuery.data?.downgrade
                ? "Schedule change"
                : quoteQuery.data && quoteQuery.data.duePaise > 0
                  ? "Continue to payment"
                  : "Apply change"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={cancelOpen} onOpenChange={setCancelOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Cancel your plan?</DialogTitle>
            <DialogDescription>
              Your paid features stay until {fmtDate(summary?.currentPeriodEnd)}. After
              that your workspace moves to the free Starter plan. Nothing is deleted and
              you can resume before the period ends.
            </DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="outline" onClick={() => setCancelOpen(false)}>Keep plan</Button>
            <Button variant="destructive" disabled={cancel.isPending}
              onClick={() => cancel.mutate(undefined, {
                onSuccess: () => setCancelOpen(false),
              })}>
              Confirm cancellation
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
