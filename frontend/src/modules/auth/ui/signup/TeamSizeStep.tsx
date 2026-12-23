"use client";

// Signup step 2 - team size: an informational price estimate for the number
// of employees. Signup itself always provisions the free Starter plan; the
// estimate never changes what is charged or provisioned.
import { ArrowRight, Users } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { inr } from "@/shared/utils/format";
import { monthlyPrice, paiseToRupees } from "@/modules/billing/calculators/pricing-core";
import { PLAN_CATALOG_FALLBACK } from "@/modules/billing/calculators/plan-catalog-fallback";

const PAID_PLANS = PLAN_CATALOG_FALLBACK.filter(
  (plan) => plan.key === "professional" || plan.key === "business",
);

export function TeamSizeStep({
  seats,
  onSeatsChange,
  onBack,
  onContinue,
  submitting,
}: {
  seats: number;
  onSeatsChange: (seats: number) => void;
  onBack: () => void;
  onContinue: () => void;
  submitting: boolean;
}) {
  const safeSeats = Math.min(100_000, Math.max(1, Number.isFinite(seats) ? seats : 1));

  return (
    <div className="space-y-6">
      <div className="space-y-1">
        <h2
          id="signup-step-heading"
          tabIndex={-1}
          className="flex items-center gap-2 rounded-sm text-lg font-semibold tracking-tight focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-4"
        >
          <Users className="h-5 w-5 text-primary-strong" aria-hidden="true" />
          How many employees will use WorkZen HR?
        </h2>
        <p className="text-sm text-muted-foreground">
          We use this only to estimate your price. Your workspace starts on the free
          Starter plan and nothing is charged now.
        </p>
      </div>

      <div className="space-y-1.5">
        <Label htmlFor="signup-seats">Employees</Label>
        <Input
          id="signup-seats"
          type="number"
          min={1}
          max={100000}
          inputMode="numeric"
          value={seats}
          onChange={(event) => {
            const parsed = Number.parseInt(event.target.value.replace(/[^0-9]/g, ""), 10);
            onSeatsChange(Number.isFinite(parsed) ? Math.min(100_000, Math.max(1, parsed)) : 1);
          }}
          className="h-10 w-32 tabular-nums"
        />
      </div>

      <div className="rounded-lg border bg-muted/40 p-4">
        <p className="text-sm font-medium">
          Estimated monthly price for {safeSeats.toLocaleString("en-IN")} employee
          {safeSeats === 1 ? "" : "s"}
        </p>
        <ul className="mt-3 space-y-2 text-sm">
          <li className="flex items-center justify-between gap-4">
            <span>Starter (up to 10 employees)</span>
            <span className="font-medium">Free</span>
          </li>
          {PAID_PLANS.map((plan) => {
            const outcome = monthlyPrice(plan.pricing, safeSeats);
            const value = outcome.ok
              ? `${inr(paiseToRupees(outcome.amountPaise))}/mo`
              : outcome.code === "SEAT_LIMIT"
                ? "Talk to sales"
                : "Custom";
            return (
              <li key={plan.key} className="flex items-center justify-between gap-4">
                <span>{plan.name}</span>
                <span className="font-medium tabular-nums">{value}</span>
              </li>
            );
          })}
          <li className="flex items-center justify-between gap-4">
            <span>Enterprise</span>
            <span className="font-medium">Talk to sales</span>
          </li>
        </ul>
        {safeSeats > 10 ? (
          <p className="mt-3 text-xs text-muted-foreground">
            Starter covers 10 employees. To add more, you will upgrade from Billing after
            signing in.
          </p>
        ) : null}
        <p className="mt-2 text-xs text-muted-foreground">
          Estimate only, exclusive of taxes. You choose a plan later from Billing.
        </p>
      </div>

      <div className="flex items-center justify-between gap-3 border-t pt-5">
        <Button type="button" variant="outline" onClick={onBack} disabled={submitting}>
          Back
        </Button>
        <Button type="button" onClick={onContinue} disabled={submitting}>
          Continue <ArrowRight className="h-4 w-4" aria-hidden="true" />
        </Button>
      </div>
    </div>
  );
}
