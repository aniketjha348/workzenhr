"use client";

// Manage subscription dialog — plan, status, billing cycle and seats,
// with the latest entitlement snapshot summary.
import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, inr } from "@/shared/utils/format";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import type { SubscriptionDTO } from "@/modules/billing/types";
import { MutButton } from "@/components/shared/MutButton";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";

export const STATUS_OPTIONS = [
  { value: "TRIAL", label: "Trial" },
  { value: "ACTIVE", label: "Active" },
  { value: "PAST_DUE", label: "Past due" },
  { value: "CANCELLED", label: "Cancelled" },
];

const SUB_STATUSES = STATUS_OPTIONS.map((o) => o.value);

// ---------- Manage subscription dialog ----------

export function ManageSubscriptionDialog({
  subscription,
  planOptions,
  canManage,
  onClose,
  onSaved,
}: {
  subscription: SubscriptionDTO | null;
  planOptions: { value: string; label: string }[];
  /** Gate for OPERATIONS+; falls back to the signed-in platform session. */
  canManage?: boolean;
  onClose: () => void;
  onSaved: () => void;
}) {
  const session = usePlatformSession();
  const allowed = canManage ?? hasPlatformRank(session?.user.role, "OPERATIONS");
  const [planKey, setPlanKey] = useState(subscription?.planKey ?? "");
  const [status, setStatus] = useState(subscription?.status ?? "TRIAL");
  const [billingCycle, setBillingCycle] = useState(subscription?.billingCycle ?? "MONTHLY");
  const [seats, setSeats] = useState(String(subscription?.seats ?? 10));

  const saveMutation = useMutation({
    mutationFn: () =>
      api.patch<{ subscription: SubscriptionDTO }>(`/api/v1/platform/subscriptions/${subscription!.id}`, {
        planKey,
        status,
        billingCycle,
        seats: Number(seats) || 1,
      }),
    onSuccess: () => {
      toast.success("Subscription updated.");
      onSaved();
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const { data: snapshotsData, isLoading: snapshotsLoading, error: snapshotsError, refetch: refetchSnapshots } = useQuery({
    queryKey: ["platform", "subscription-snapshots", subscription?.id],
    queryFn: () =>
      api.get<{ rows: { id: string; reason: string; planVersion: number; perSeatMonthlyPaise: number; modules: string[]; createdAt: string }[] }>(
        `/api/v1/platform/subscriptions/${subscription!.id}/snapshots`
      ),
    enabled: !!subscription,
  });
  const latestSnapshot = snapshotsData?.rows?.[0] ?? null;

  const seatsNum = Number(seats);
  const valid = !!planKey && SUB_STATUSES.includes(status) && seatsNum >= 1 && seatsNum <= 100000;

  return (
    <Dialog open={!!subscription} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-w-lg rounded-lg">
        <DialogHeader>
          <DialogTitle>Manage subscription</DialogTitle>
          <DialogDescription>
            {subscription ? `${subscription.tenantName} · started ${fmtDate(subscription.startedAt)}` : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-4">
          <div className="rounded-lg border border-warning/30 bg-warning-subtle px-3 py-2.5 text-xs text-warning-foreground dark:text-warning">
            <p className="font-medium">Manual/comped assignment — not a paid invoice</p>
            <p className="mt-0.5">
              Changing a tenant&apos;s plan here updates the subscription record directly. No payment is collected or
              marked paid; renewal settlement remains gateway-confirmed.
            </p>
          </div>
          {!allowed && (
            <p className="text-xs text-muted-foreground">
              Subscription changes require an Operations or Super Admin platform session.
            </p>
          )}
          <div className="grid gap-1.5">
            <Label id="sub-plan-label">Plan</Label>
            <Select value={planKey} onValueChange={setPlanKey} disabled={!allowed}>
              <SelectTrigger id="sub-plan" aria-labelledby="sub-plan-label" className="w-full">
                <SelectValue placeholder="Choose a plan" />
              </SelectTrigger>
              <SelectContent>
                {planOptions.map((p) => (
                  <SelectItem key={p.value} value={p.value}>
                    {p.label}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="grid gap-1.5">
              <Label id="sub-status-label">Status</Label>
              <Select value={status} onValueChange={setStatus} disabled={!allowed}>
                <SelectTrigger id="sub-status" aria-labelledby="sub-status-label" className="w-full">
                  <SelectValue placeholder="Status" />
                </SelectTrigger>
                <SelectContent>
                  {STATUS_OPTIONS.map((o) => (
                    <SelectItem key={o.value} value={o.value}>
                      {o.label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="grid gap-1.5">
              <Label id="sub-billing-cycle-label">Billing cycle</Label>
              <Select value={billingCycle} onValueChange={setBillingCycle} disabled={!allowed}>
                <SelectTrigger id="sub-billing-cycle" aria-labelledby="sub-billing-cycle-label" className="w-full">
                  <SelectValue placeholder="Cycle" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="MONTHLY">Monthly</SelectItem>
                  <SelectItem value="YEARLY">Yearly</SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="sub-seats">Seats</Label>
            <Input
              id="sub-seats"
              type="number"
              min={1}
              value={seats}
              onChange={(e) => setSeats(e.target.value)}
              disabled={!allowed}
              className="w-36"
            />
            <p className="text-xs text-muted-foreground">Licensed employee seats billed each cycle.</p>
          </div>
          <div className="rounded-lg border bg-muted/30 px-3 py-2.5 text-xs text-muted-foreground">
            {snapshotsLoading ? (
              <span className="animate-pulse">Loading entitlement snapshot…</span>
            ) : snapshotsError ? (
              <div className="flex items-center justify-between gap-2">
                <span className="text-destructive">Could not load entitlement snapshot.</span>
                <Button variant="ghost" size="sm" onClick={() => void refetchSnapshots()}>Try again</Button>
              </div>
            ) : latestSnapshot ? (
              <>
                Entitlement snapshot:{" "}
                <span className="font-medium text-foreground">{latestSnapshot.reason}</span> · plan v
                {latestSnapshot.planVersion} · {inr(latestSnapshot.perSeatMonthlyPaise / 100)}/seat/mo ·{" "}
                {latestSnapshot.modules.length} modules · {fmtDate(latestSnapshot.createdAt)}
              </>
            ) : (
              "No entitlement snapshot yet — legacy plan terms apply. Use Reprice to freeze the plan's current terms."
            )}
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={saveMutation.isPending}>
            Cancel
          </Button>
          <MutButton loading={saveMutation.isPending} disabled={!valid || !allowed} onClick={() => saveMutation.mutate()}>
            Save changes
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
