import { useState } from "react"
import Link from "next/link"
import { Calculator, Check } from "lucide-react"
import { cn } from "@/lib/utils"
import { SectionHeading } from "./section-heading"
import { PRICING_PLANS, PRICING_MODULES } from "./data-content"

export function PricingSection({
  billingCycle,
  setBillingCycle,
  openDemo,
}: {
  navigate: (to: string) => void
  billingCycle: "monthly" | "annual"
  setBillingCycle: React.Dispatch<React.SetStateAction<"monthly" | "annual">>
  openDemo: () => void
}) {
  const [headcount, setHeadcount] = useState(25)

  const allModules = [
    {
      key: "CORE",
      name: "Core HR & Self-Service",
      priceMonthly: 0,
      tagline: "Employee records, org chart, daily attendance, leave management and mobile ESS.",
    },
    ...PRICING_MODULES,
  ]

  return (
    <section id="pricing" aria-labelledby="pricing-heading" className="scroll-mt-20 pt-14 pb-10 sm:pt-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="pricing-heading"
          align="center"
          title="Simple plans. Clear limits. No setup fee."
          description="Start with core HR for up to 10 employees at no cost. Paid plans add payroll, reporting, recruitment and shifts — billed per active employee."
        />

        {/* Monthly / Annual Billing Switch */}
        <div className="mt-8 flex flex-wrap items-center justify-center gap-2.5 sm:gap-3">
          <span
            id="monthly-billing-label"
            className={cn("whitespace-nowrap text-xs font-medium sm:text-sm", billingCycle === "monthly" ? "text-stone-900" : "text-stone-500")}
          >
            Monthly billing
          </span>
          <button
            type="button"
            role="switch"
            aria-checked={billingCycle === "annual"}
            aria-labelledby="monthly-billing-label annual-billing-label"
            onClick={() => setBillingCycle((c) => (c === "monthly" ? "annual" : "monthly"))}
            className={cn(
              "relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
              billingCycle === "annual" ? "bg-emerald-800" : "bg-stone-300"
            )}
          >
            <span
              className={cn(
                "inline-block h-4 w-4 transform rounded-full bg-white transition-transform",
                billingCycle === "annual" ? "translate-x-6" : "translate-x-1"
              )}
            />
          </button>
          <span
            id="annual-billing-label"
            className={cn("inline-flex items-center gap-1.5 whitespace-nowrap text-xs font-medium sm:text-sm", billingCycle === "annual" ? "text-stone-900" : "text-stone-500")}
          >
            Annual billing
            <span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-semibold text-emerald-800 ring-1 ring-emerald-700/20">
              Save 2 months
            </span>
          </span>
        </div>

        {/* Pricing Cards Grid */}
        <div className="mt-10 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {PRICING_PLANS.map((plan) => {
            const price = billingCycle === "annual" ? plan.annual : plan.monthly
            return (
              <div
                key={plan.key}
                className={cn(
                  "flex flex-col rounded-xl border bg-white p-6 transition-colors",
                  plan.popular
                    ? "border-emerald-700 ring-1 ring-emerald-700/25 shadow-[0_16px_40px_-24px_rgba(6,78,59,0.28)]"
                    : "border-stone-200 hover:border-stone-300"
                )}
              >
                <div className="flex items-center justify-between gap-2">
                  <h3 className="text-base font-semibold text-stone-900">{plan.name}</h3>
                  {plan.popular && (
                    <span className="rounded-full bg-emerald-50 px-2.5 py-0.5 text-[11px] font-semibold text-emerald-800 ring-1 ring-emerald-700/20">
                      Recommended for payroll teams
                    </span>
                  )}
                </div>
                <p className="mt-1.5 min-h-[36px] text-xs leading-relaxed text-stone-600">{plan.description}</p>

                <div className="mt-5 flex items-baseline gap-1.5">
                  <span className="text-3xl font-bold tracking-tight tabular-nums text-stone-900">
                    {price === 0 ? "Free" : `₹${Number.isInteger(price) ? price : price.toFixed(2)}`}
                  </span>
                  {price > 0 && (
                    <span className="text-xs text-stone-500">
                      /emp/{billingCycle === "annual" ? "mo billed annually" : "mo"}
                    </span>
                  )}
                </div>
                <p className="mt-1 text-xs font-medium text-emerald-800">{plan.maxEmployees}</p>
                {billingCycle === "annual" && price > 0 && (
                  <p className="mt-1 text-[11px] text-stone-500">Billed ₹{price * 12} per employee per year</p>
                )}

                <ul className="mt-6 flex-1 space-y-2.5 border-t border-stone-100 pt-5">
                  {plan.features.map((feat) => (
                    <li key={feat} className="flex items-start gap-2.5 text-xs leading-relaxed text-stone-700">
                      <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-800" aria-hidden="true" />
                      <span>{feat}</span>
                    </li>
                  ))}
                </ul>

                {billingCycle === "annual" && price > 0 ? (
                  <button
                    type="button"
                    onClick={openDemo}
                    className={cn(
                      "mt-6 inline-flex h-10 w-full items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
                      plan.popular
                        ? "bg-emerald-800 text-white hover:bg-emerald-900"
                        : "border border-stone-300 bg-white text-stone-800 hover:bg-stone-50"
                    )}
                  >
                    Contact for annual plan
                  </button>
                ) : (
                  <Link
                    href={`/signup?plan=${plan.key}`}
                    className={cn(
                      "mt-6 inline-flex h-10 w-full items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
                      plan.popular
                        ? "bg-emerald-800 text-white hover:bg-emerald-900"
                        : "border border-stone-300 bg-white text-stone-800 hover:bg-stone-50"
                    )}
                  >
                    {plan.cta}
                  </Link>
                )}
              </div>
            )
          })}
        </div>

        {/* Clean Interactive Team Size Cost Estimator */}
        <div className="mt-10 rounded-xl border border-stone-200 bg-white p-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2 text-sm font-semibold text-stone-900">
              <Calculator className="h-4 w-4 text-emerald-800" />
              Estimate your monthly spend
            </div>
            <span className="rounded-md bg-stone-100 px-3 py-1 font-mono text-xs font-semibold text-stone-900">
              {headcount} employees
            </span>
          </div>
          <input
            type="range"
            min={5}
            max={250}
            step={5}
            value={headcount}
            onChange={(e) => setHeadcount(Number(e.target.value))}
            aria-label="Estimated employee headcount"
            className="mt-4 h-2 w-full cursor-pointer accent-emerald-800"
          />
          <div className="mt-5 grid grid-cols-2 gap-4 border-t border-stone-100 pt-4 text-xs sm:grid-cols-4">
            {PRICING_PLANS.map((p) => {
              const rate = billingCycle === "annual" ? p.annual : p.monthly
              const isStarterOver = p.key === "STARTER" && headcount > 10
              const total = Math.round(rate * headcount)
              return (
                <div key={p.key}>
                  <p className="font-medium text-stone-500">{p.name}</p>
                  <p className="mt-1 text-base font-semibold tabular-nums text-stone-900">
                    {isStarterOver ? "Max 10 emp" : rate === 0 ? "₹0 / mo" : `₹${total.toLocaleString("en-IN")} / mo`}
                  </p>
                </div>
              )
            })}
          </div>
        </div>

        {/* Module Composition — 4x2 Balanced Hairline Grid */}
        <div className="mt-14 border-t border-stone-200 pt-10">
          <div className="max-w-2xl">
            <h2 className="text-lg font-semibold text-stone-900">Every plan is a bundle of modules</h2>
            <p className="mt-1 text-sm text-stone-600">
              Each module has a transparent per-employee price. A plan costs the exact sum of its modules — no hidden tiers or paywalled basics.
              {billingCycle === "annual" && " Prices below show the annual-equivalent monthly rate (annual price ÷ 12)."}
            </p>
          </div>
          <div className="mt-7 grid gap-x-8 gap-y-6 sm:grid-cols-2 lg:grid-cols-4">
            {allModules.map((m) => (
              <div key={m.key} className="border-t border-stone-200 pt-4">
                <div className="flex items-baseline justify-between gap-2">
                  <p className="text-sm font-semibold text-stone-900">{m.name}</p>
                  <p className="shrink-0 font-mono text-xs font-semibold text-emerald-800">
                    {m.priceMonthly === 0
                      ? "Included"
                      : `₹${billingCycle === "annual" ? (m.priceMonthly * 10 / 12).toFixed(2) : m.priceMonthly}/emp`}
                  </p>
                </div>
                <p className="mt-1.5 text-xs leading-relaxed text-stone-600">{m.tagline}</p>
              </div>
            ))}
          </div>
        </div>

        <div className="mt-10 grid gap-4 border-t border-stone-200 pt-8 text-xs text-stone-600 sm:grid-cols-3">
          <p><strong className="text-stone-900">No setup fee.</strong> Create a workspace and invite your team without a services invoice.</p>
          <p><strong className="text-stone-900">Free first.</strong> Start on the free plan and upgrade only when you need payroll or advanced modules.</p>
          <p><strong className="text-stone-900">Cancel anytime.</strong> Export employees, attendance and reports as CSV whenever you need.</p>
        </div>

        <p className="mt-6 text-xs text-stone-500">
          All prices in INR, exclusive of 18% GST (added at checkout with a GST invoice). Annual plans are billed once per year. Starter is free forever for up to 10 employees.
        </p>
      </div>
    </section>
  )
}
