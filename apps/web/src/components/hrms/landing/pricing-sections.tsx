import Link from "next/link"
import { Check, Puzzle, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { cn } from "@/lib/utils"
import { SectionHeading } from "./section-heading"
import { PRICING_PLANS, PRICING_MODULES } from "./data-content"

export function PricingSection({
  navigate,
  billingCycle,
  setBillingCycle,
  openDemo,
}: {
  navigate: (to: string) => void
  billingCycle: "monthly" | "annual"
  setBillingCycle: React.Dispatch<React.SetStateAction<"monthly" | "annual">>
  openDemo: () => void
}) {
  return (
    <section id="pricing" aria-labelledby="pricing-heading" className="scroll-mt-20 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="pricing-heading"
          eyebrow="Pricing"
          title="Simple plans. Clear limits. No setup fee."
          description="Start with core HR for up to 10 employees at no cost. Paid plans add payroll, reporting, recruitment and enterprise controls. Every plan is billed per employee, and annual billing gives you two months free."
        />

        <div className="mt-6 flex flex-col items-center justify-center gap-2 text-center">
          <p className="text-sm font-medium text-stone-700">Not sure which plan fits? Bring your headcount and payroll flow to a 15-minute walkthrough.</p>
          <Button asChild variant="outline" className="border-stone-300 text-stone-700 hover:bg-stone-50">
            <button type="button" onClick={openDemo}><Video className="mr-2 h-4 w-4 text-emerald-700" />Book a live demo</button>
          </Button>
        </div>

        {/* Monthly / Annual Billing Switch */}
        <div className="mt-8 flex items-center justify-center gap-3">
          <span id="monthly-billing-label" className={cn("text-sm font-medium", billingCycle === "monthly" ? "text-stone-900" : "text-stone-500")}>
            Monthly billing
          </span>
          <button
            type="button"
            role="switch"
            aria-checked={billingCycle === "annual"}
            aria-labelledby="monthly-billing-label annual-billing-label"
            onClick={() => setBillingCycle((c) => (c === "monthly" ? "annual" : "monthly"))}
            className={cn(
              "relative inline-flex h-6 w-11 items-center rounded-full transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600",
              billingCycle === "annual" ? "bg-emerald-700" : "bg-stone-300"
            )}
          >
            <span
              className={cn(
                "inline-block h-4 w-4 transform rounded-full bg-white transition-transform",
                billingCycle === "annual" ? "translate-x-6" : "translate-x-1"
              )}
            />
          </button>
          <span id="annual-billing-label" className={cn("text-sm font-medium", billingCycle === "annual" ? "text-stone-900" : "text-stone-500")}>
            Annual billing{" "}
            <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-xs font-semibold text-emerald-800">
              Save 2 months
            </span>
          </span>
        </div>

        {/* Pricing Cards Grid */}
        <div className="mt-9 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
          {PRICING_PLANS.map((plan) => {
            const price = billingCycle === "annual" ? plan.annual : plan.monthly
            return (
              <div
                key={plan.key}
                className={cn(
                  "relative flex flex-col rounded-lg border bg-white p-6 transition-colors",
                  plan.popular
                    ? "border-emerald-600 ring-1 ring-emerald-600"
                    : "border-stone-200 hover:border-stone-300"
                )}
              >
                {plan.popular && (
                  <span className="absolute -top-3 left-1/2 -translate-x-1/2 rounded-full bg-emerald-700 px-3 py-0.5 text-[11px] font-semibold text-white shadow-sm">
                    Most popular
                  </span>
                )}

                <div>
                  <h3 className="text-base font-semibold text-stone-900">{plan.name}</h3>
                  <p className="mt-1 text-xs text-stone-500 min-h-[32px]">{plan.description}</p>
                </div>

                <div className="mt-5 flex items-baseline gap-1.5">
                  <span className="text-3xl font-bold tracking-tight text-stone-900">
                    {price === 0 ? "Free" : `₹${Number.isInteger(price) ? price : price.toFixed(2)}`}
                  </span>
                  {price > 0 && (
                    <span className="text-xs text-stone-500">
                      /emp/{billingCycle === "annual" ? "mo billed annually" : "mo"}
                    </span>
                  )}
                </div>
                <p className="mt-1 text-xs font-medium text-emerald-700">{plan.maxEmployees}</p>
                {billingCycle === "annual" && price > 0 && (
                  <p className="mt-1 text-[11px] text-stone-500">Billed ₹{price * 12} per employee per year</p>
                )}

                <ul className="mt-6 flex-1 space-y-2.5 border-t border-stone-100 pt-5">
                  {plan.features.map((feat) => (
                    <li key={feat} className="flex items-start gap-2.5 text-xs text-stone-700">
                      <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-700" aria-hidden="true" />
                      <span>{feat}</span>
                    </li>
                  ))}
                </ul>

                {plan.key === "ENTERPRISE" ? (
                  <button
                    type="button"
                    onClick={openDemo}
                    className={cn(
                      "mt-6 inline-flex h-10 w-full items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600",
                      "border border-stone-300 bg-white text-stone-800 hover:bg-stone-50",
                    )}
                  >
                    {plan.cta}
                  </button>
                ) : (
                  <Link
                    href={`/signup?plan=${plan.key}`}
                    className={cn(
                      "mt-6 inline-flex h-10 w-full items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600",
                      plan.popular
                        ? "bg-emerald-700 text-white hover:bg-emerald-800"
                        : "border border-stone-300 bg-white text-stone-800 hover:bg-stone-50",
                    )}
                  >
                    {plan.cta}
                  </Link>
                )}
              </div>
            )
          })}
        </div>

        {/* Module composition — plans are bundles of individually priced modules */}
        <div className="mt-10 rounded-lg border border-stone-200 bg-stone-50/60 p-6">
          <div className="flex items-center gap-2">
            <Puzzle className="h-4 w-4 text-emerald-700" aria-hidden />
            <h3 className="text-sm font-semibold text-stone-900">Every plan is a bundle of modules</h3>
          </div>
          <p className="mt-1 text-xs text-stone-500">
            Each module has a per-employee/month price. A plan costs exactly the sum of its modules — no hidden bundles, no paywalled basics.
          </p>
          <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {PRICING_MODULES.map((m) => (
              <div key={m.key} className="rounded-md border border-stone-200 bg-white p-3">
                <div className="flex items-baseline justify-between gap-2">
                  <p className="text-xs font-semibold text-stone-800">{m.name}</p>
                  <p className="shrink-0 text-sm font-bold text-emerald-700">₹{m.priceMonthly}<span className="text-[10px] font-normal text-stone-400">/emp/mo</span></p>
                </div>
                <p className="mt-1 text-[11px] leading-relaxed text-stone-500">{m.tagline}</p>
              </div>
            ))}
          </div>
          <p className="mt-4 text-[11px] leading-relaxed text-stone-500">
            Example: Professional = Payroll ₹25 + Shifts & Overtime ₹10 + Reports & Audit ₹10 = <strong className="text-stone-700">₹45/employee/month</strong>. Core HR and self-service are included in every plan. A 25-person team on Professional pays ₹1,125 per month, or ₹9,000 per year.
          </p>
        </div>

        <div className="mt-8 grid gap-3 text-xs text-stone-600 sm:grid-cols-3">
          <p><strong className="text-stone-900">No setup fee.</strong> Create a workspace and invite your team without a services invoice.</p>
          <p><strong className="text-stone-900">Free first.</strong> Start on the free plan and upgrade only when you need payroll or advanced modules.</p>
          <p><strong className="text-stone-900">Cancel anytime.</strong> Export employees, attendance and reports as CSV whenever you need.</p>
        </div>

        <p className="mt-6 text-center text-xs text-stone-500">
          All prices in INR, exclusive of 18% GST. Annual plans are billed once per year. Enterprise onboarding is scoped with our team.
        </p>
      </div>
    </section>
  )
}
