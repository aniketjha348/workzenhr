import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { scrollToSection } from "./scroll"

const STATUTORY_ROWS = [
  {
    label: "EPF & EPS",
    rate: "12% + 12%",
    detail: "12% employee deduction on capped basic pay (₹15,000; ₹25,000 from Oct 2026), with employer splits across EPS, EPF, EDLI and admin charges.",
  },
  {
    label: "ESIC",
    rate: "0.75% + 3.25%",
    detail: "Applies automatically when monthly gross pay is ₹21,000 or below, prorated by days worked.",
  },
  {
    label: "Professional tax",
    rate: "State slabs",
    detail: "Pre-loaded state tax slabs for Karnataka, Maharashtra (with the ₹300 February rule), West Bengal, and more.",
  },
  {
    label: "TDS (FY 2026-27)",
    rate: "New & Old",
    detail: "Full-year income tax calculation for both New and Old regimes, including §87A rebate, surcharge and 4% cess. FY 2026-27 slabs follow FY 2025-26 pending the Finance Act 2026.",
  },
] as const

export function HomeCompliancePreview() {
  return (
    <section aria-labelledby="home-compliance-heading" className="border-t border-stone-200 bg-stone-50/50 py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal className="grid items-start gap-12 lg:grid-cols-12">
          <div className="lg:col-span-5">
            <h2 id="home-compliance-heading" className="text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">
              Indian payroll rules, built in
            </h2>
            <p className="mt-4 leading-relaxed text-stone-600">
              EPF, ESIC, professional tax, TDS, and gratuity are pre-configured by state and financial year.
              Each payroll run saves the rule set it used, so you never have to guess why a number changed.
            </p>
            <div className="mt-7">
              <Button
                variant="outline"
                className="border-stone-300 bg-white text-stone-700 hover:bg-stone-50"
                onClick={() => scrollToSection("compliance")}
              >
                See compliance details
              </Button>
            </div>
            <p className="mt-4 text-xs text-stone-500">
              Rates reflect the FY 2026-27 rule set, including the EPF ceiling revision effective Oct 2026. TDS slabs follow FY 2025-26 pending the Finance Act 2026. Last reviewed 23 Nov 2026. Verify against the latest EPFO/ESIC circulars before go-live.
            </p>
          </div>

          <div className="bento-card divide-y divide-stone-200 lg:col-span-7">
            {STATUTORY_ROWS.map((item) => (
              <div key={item.label} className="grid gap-2 px-5 py-5 sm:grid-cols-12 sm:items-baseline sm:gap-4">
                <div className="flex items-baseline justify-between gap-2 sm:col-span-4 sm:block">
                  <p className="text-sm font-semibold text-stone-900">{item.label}</p>
                  <p className="mt-0.5 font-mono text-xs font-medium text-emerald-800">{item.rate}</p>
                </div>
                <p className="text-sm leading-relaxed text-stone-600 sm:col-span-8">{item.detail}</p>
              </div>
            ))}
          </div>
        </Reveal>
      </div>
    </section>
  )
}
