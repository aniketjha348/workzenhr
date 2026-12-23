"use client";

// Pricing — plans are fetched from the public plans endpoint; while the
// billing service is unavailable, a local fallback keeps the page complete.

import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Check } from "lucide-react";
import { Button } from "@/components/ui/button";
import { api } from "@/shared/middleware/client-api.client";
import { inr } from "@/shared/utils/format";
import { navigate } from "@/components/layout/router.client";
import { cn } from "@/shared/utils/cn";
import { Reveal, SectionHeading } from "../Reveal";
import { FALLBACK_PLANS, PLAN_ORDER, normalizePlan, planQuote, type BillingCycle, type MarketingPlan } from "./pricing-plan-data";

export function Pricing({ initialPlans }: { initialPlans?: MarketingPlan[] }) {
  // Server-rendered home passes live catalogue plans so the correct prices
  // are in the initial HTML (SEO) without a QueryClient. The SPA shell
  // (MarketingApp) mounts Pricing without the prop and keeps fetching.
  if (initialPlans) return <PricingView plans={initialPlans} />;
  return <PricingWithQuery />;
}

function PricingWithQuery() {
  const { data } = useQuery({
    queryKey: ["marketing", "public-plans"],
    queryFn: () => api.get<{ rows?: unknown[] }>("/api/v1/public/plans"),
    staleTime: 60_000,
  });

  const plans = useMemo<MarketingPlan[]>(() => {
    const rows = (data?.rows ?? [])
      .map(normalizePlan)
      .filter((plan): plan is MarketingPlan => plan !== null);
    const source = rows.length > 0 ? rows : FALLBACK_PLANS;
    return [...source].sort(
      (a, b) => (PLAN_ORDER[a.key] ?? a.priceMonthly) - (PLAN_ORDER[b.key] ?? b.priceMonthly)
    );
  }, [data]);

  return <PricingView plans={plans} />;
}

function PricingView({ plans: sourcePlans }: { plans: MarketingPlan[] }) {
  const [cycle, setCycle] = useState<BillingCycle>("monthly");
  const [seatsText, setSeatsText] = useState("10");
  const seats = Math.min(100000, Math.max(1, Number.parseInt(seatsText, 10) || 1));

  const plans = useMemo<MarketingPlan[]>(
    () =>
      [...sourcePlans].sort(
        (a, b) => (PLAN_ORDER[a.key] ?? a.priceMonthly) - (PLAN_ORDER[b.key] ?? b.priceMonthly)
      ),
    [sourcePlans]
  );

  // The badge must not promise "2 months free" when a plan's annual policy is
  // TWELVE_MONTHS or CUSTOM.
  const annualTwoMonthsFree =
    plans.length > 0 && plans.every((plan) => plan.pricing.annualPolicy === "TWO_MONTHS_FREE");

  return (
    <section
      id="pricing"
      aria-labelledby="pricing-heading"
      className="scroll-mt-20 py-20 sm:py-24"
    >
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <SectionHeading
          id="pricing-heading"
          eyebrow="Pricing"
          title="Pricing that grows when you do"
          description="Per-employee pricing across every module. No setup fees, no per-payslip charges, no surprises on the invoice."
        />

        <Reveal className="mt-10 flex flex-col items-center gap-3 sm:flex-row sm:justify-center">
          <div
            role="group"
            aria-label="Billing cycle"
            className="inline-flex h-10 w-fit items-center justify-center rounded-full bg-muted p-1 text-muted-foreground"
          >
            {(
              [
                { value: "monthly", label: "Monthly" },
                { value: "annual", label: "Annual" },
              ] as const
            ).map((option) => (
              <button
                key={option.value}
                type="button"
                data-compact=""
                aria-pressed={cycle === option.value}
                onClick={() => setCycle(option.value)}
                className={cn(
                  "inline-flex h-full items-center justify-center rounded-full border border-transparent px-5 text-sm font-medium whitespace-nowrap transition-[color,box-shadow] focus-visible:outline-1 focus-visible:outline-ring focus-visible:ring-[3px] focus-visible:ring-ring/50",
                  cycle === option.value
                    ? "bg-background text-foreground shadow-xs dark:border-input dark:bg-input/30"
                    : "text-muted-foreground hover:text-foreground"
                )}
              >
                {option.label}
              </button>
            ))}
          </div>
          <span
            className={cn(
              "inline-flex items-center rounded-full border px-2.5 py-1 text-xs font-medium transition-opacity",
              cycle === "annual"
                ? "border-primary/20 bg-primary/10 text-primary-strong"
                : "border-border text-muted-foreground"
            )}
          >
            {annualTwoMonthsFree ? "2 months free" : "Annual billing available"}
          </span>
        </Reveal>

        <Reveal className="mt-6 flex flex-col items-center gap-3 sm:flex-row sm:justify-center">
          <label htmlFor="pricing-seats" className="text-sm font-medium">
            Employees
          </label>
          <input
            id="pricing-seats-range"
            type="range"
            min={1}
            // Same maximum as the number input and the `seats` clamp: a lower
            // slider cap silently dropped the quote when touched.
            max={100000}
            value={seats}
            onChange={(e) => setSeatsText(e.target.value)}
            aria-label="Employees slider"
            className="w-56 rounded-sm accent-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          />
          <input
            id="pricing-seats"
            type="number"
            min={1}
            max={100000}
            value={seatsText}
            onChange={(e) => setSeatsText(e.target.value.replace(/[^0-9]/g, "").slice(0, 6))}
            className="h-9 w-24 rounded-md border border-input bg-card px-2 text-sm tabular-nums outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
          />
          <span className="text-xs text-muted-foreground">Live quote for your team size</span>
        </Reveal>

        <div className="mt-12 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
          {plans.map((plan, i) => {
            const quote = planQuote(plan, cycle, seats);
            return (
            <Reveal key={plan.key} delay={i * 0.06} className="h-full">
              <article
                className={cn(
                  "relative flex h-full flex-col rounded-xl border bg-card p-6 shadow-sm",
                  plan.isPopular &&
                    "border-primary shadow-md shadow-primary/10 lg:-translate-y-2 dark:shadow-primary/20"
                )}
              >
                {plan.isPopular && (
                  <span className="absolute -top-3 left-1/2 -translate-x-1/2 whitespace-nowrap rounded-full bg-primary px-3 py-1 text-xs font-semibold text-primary-foreground shadow-sm">
                    Most popular
                  </span>
                )}

                <h3 className="text-base font-semibold tracking-tight">{plan.name}</h3>
                <p className="mt-1 text-sm text-muted-foreground">{plan.description}</p>

                <div className="mt-5 flex flex-wrap items-baseline gap-x-1.5 gap-y-1">
                  {quote.kind === "overLimit" ? (
                    <>
                      <span className="text-4xl font-semibold tracking-tight">—</span>
                      <span className="text-xs leading-tight text-muted-foreground">
                        Up to {quote.maxSeats.toLocaleString("en-IN")} employees
                        <br />on this plan
                      </span>
                    </>
                  ) : quote.kind === "free" ? (
                    <span className="text-4xl font-semibold tracking-tight">Free</span>
                  ) : (
                    <>
                      <span className="text-4xl font-semibold tabular-nums tracking-tight">
                        {inr(quote.kind === "invalid" ? quote.legacyRupees : quote.totalRupees)}
                      </span>
                      <span className="text-xs leading-tight text-muted-foreground">
                        for {seats.toLocaleString("en-IN")} employees
                        <br />/ {cycle === "monthly" ? "month" : "year"}
                        {quote.kind === "priced" && ` · ${inr(quote.effectivePerSeat)}/employee`}
                      </span>
                    </>
                  )}
                </div>
                <p className="mt-1.5 text-xs text-muted-foreground">
                  {plan.pricing.includedSeats > 0
                    ? `${plan.pricing.includedSeats} seats included free · `
                    : ""}
                  Up to {plan.pricing.maxSeats.toLocaleString("en-IN")} employees
                </p>

                <ul className="mt-6 flex-1 space-y-2.5">
                  {plan.features.map((feature) => (
                    <li key={feature} className="flex items-start gap-2.5 text-sm">
                      <Check
                        className="mt-0.5 h-4 w-4 shrink-0 text-primary-strong"
                        strokeWidth={2.5}
                        aria-hidden="true"
                      />
                      <span className="text-muted-foreground">{feature}</span>
                    </li>
                  ))}
                </ul>

                <Button
                  variant={plan.isPopular ? "default" : "outline"}
                  className="mt-6 w-full"
                  onClick={() =>
                    navigate(plan.key === "enterprise" || quote.kind === "overLimit" ? "/demo" : `/signup?plan=${plan.key}`)
                  }
                >
                  {plan.key === "enterprise" || quote.kind === "overLimit"
                    ? "Talk to sales"
                    : quote.kind === "free"
                      ? "Start free"
                      : `Choose ${plan.name}`}
                </Button>
              </article>
            </Reveal>
            );
          })}
        </div>

        <Reveal className="mt-10">
          <p className="text-center text-xs leading-relaxed text-muted-foreground">
            All prices in INR and exclusive of applicable taxes. Start on the free plan and upgrade
            whenever you need more.
          </p>
        </Reveal>
      </div>
    </section>
  );
}
