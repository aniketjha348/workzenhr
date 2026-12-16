"use client";

// Signup step 0 — Plan: extracted verbatim from `SignupPage.tsx`.
import { ArrowRight, Check } from "lucide-react";
import { inr } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { Button } from "@/components/ui/button";
import { Link } from "@/components/layout/router.client";
import type { SignupPlan } from "./signup-schema";

export function PlanStep({
  plans,
  effectivePlanKey,
  onSelectPlan,
  onContinue,
}: {
  plans: SignupPlan[];
  effectivePlanKey: string;
  onSelectPlan: (key: string) => void;
  onContinue: () => void;
}) {
  return (
    <div className="space-y-6">
      <div className="space-y-1">
        <h2 className="text-lg font-semibold tracking-tight">Choose your plan</h2>
        <p className="text-sm text-muted-foreground">
          Per-employee monthly pricing, billed in INR. You can change plans at any time.
        </p>
      </div>
      <div className="grid gap-3 sm:grid-cols-2">
        {plans.map((plan) => (
          <button
            key={plan.key}
            type="button"
            onClick={() => onSelectPlan(plan.key)}
            aria-pressed={effectivePlanKey === plan.key}
            disabled={plan.priceMonthly > 0}
            className={cn(
              "rounded-lg border p-4 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-60",
              effectivePlanKey === plan.key ? "border-primary bg-primary/5 ring-1 ring-primary" : "bg-card enabled:hover:border-foreground/25"
            )}
          >
            <div className="flex items-center justify-between gap-2">
              <p className="text-sm font-semibold">{plan.name}</p>
              {plan.isPopular && (
                <span className="rounded-full bg-primary/10 px-2 py-0.5 text-xs font-medium text-primary">
                  Popular
                </span>
              )}
            </div>
            <p className="mt-2 text-2xl font-semibold tracking-tight tabular-nums">
              {plan.priceMonthly === 0 ? "Free" : inr(plan.priceMonthly)}
              {plan.priceMonthly !== 0 && (
                <span className="text-xs font-normal text-muted-foreground"> /employee/mo</span>
              )}
            </p>
            <ul className="mt-3 space-y-1.5">
              {plan.features.slice(0, 6).map((feature) => (
                <li key={feature} className="flex items-start gap-1.5 text-xs text-muted-foreground">
                  <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-primary" aria-hidden="true" />
                  {feature}
                </li>
              ))}
            </ul>
            <p className="mt-3 border-t pt-2.5 text-xs font-medium text-primary">
              {plan.priceMonthly === 0 ? "No card required" : "Requires a sales walkthrough"}
            </p>
          </button>
        ))}
      </div>
      <div className="flex justify-end border-t pt-5">
        <Button type="button" onClick={onContinue}>
          Continue <ArrowRight className="h-4 w-4" aria-hidden="true" />
        </Button>
      </div>
    </div>
  );
}
