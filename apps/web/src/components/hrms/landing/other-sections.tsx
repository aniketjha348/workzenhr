import { Check, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { SectionHeading } from "./section-heading"
import { INDUSTRIES, INTEGRATIONS } from "./data-content"

export function IndustriesSection() {
  return (
    <section id="industries" aria-labelledby="industries-heading" className="scroll-mt-20 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="industries-heading"
          eyebrow="Industries"
          title="Shaped for your kind of work"
          description="One platform, configured for how your industry actually runs."
        />

        <div className="mt-10 grid gap-5 sm:grid-cols-2">
          {INDUSTRIES.map((ind, i) => (
            <Reveal key={ind.key} delayMs={i * 50} className="h-full">
              <article className="h-full rounded-lg border border-stone-200 bg-white p-7 transition-colors hover:border-emerald-300">
                <div className="flex items-center gap-3.5">
                  <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                    <ind.icon className="h-5 w-5" />
                  </span>
                  <div>
                    <p className="text-xs font-semibold uppercase tracking-wider text-stone-400">{ind.label}</p>
                    <h3 className="text-base font-semibold tracking-tight text-stone-900">{ind.headline}</h3>
                  </div>
                </div>
                <p className="mt-4 text-sm leading-relaxed text-stone-600">{ind.desc}</p>
                <ul className="mt-4 space-y-2 border-t border-stone-100 pt-4">
                  {ind.bullets.map((b) => (
                    <li key={b} className="flex items-start gap-2.5 text-sm text-stone-700">
                      <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                      <span>{b}</span>
                    </li>
                  ))}
                </ul>
              </article>
            </Reveal>
          ))}
        </div>
      </div>
    </section>
  )
}

export function IntegrationsSection({ openDemo }: { openDemo?: () => void } = {}) {
  return (
    <section id="integrations" aria-labelledby="integrations-heading" className="scroll-mt-20 border-t border-stone-200 bg-white py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="flex flex-col gap-6 sm:flex-row sm:items-end sm:justify-between">
          <SectionHeading
            id="integrations-heading"
            title="Built to fit your existing workflow"
            description="Import spreadsheets, capture mobile check-ins, handle billing, or connect external tools through the API."
          />
          {openDemo && (
            <Button variant="outline" className="w-fit shrink-0 border-stone-300 text-stone-700 hover:bg-stone-50" onClick={openDemo}>
              <Video className="mr-2 h-4 w-4 text-emerald-800" />
              Book a walkthrough
            </Button>
          )}
        </div>

        <div className="mt-10 grid gap-8 sm:grid-cols-2 lg:grid-cols-4">
          {INTEGRATIONS.map((intg, i) => (
            <Reveal key={intg.name} delayMs={i * 30} className="h-full">
              <div className="flex h-full flex-col border-t border-stone-200 pt-5">
                <intg.icon className="h-5 w-5 text-emerald-800" />
                <p className="mt-3 text-sm font-semibold text-stone-900">{intg.name}</p>
                <p className="mt-1 text-xs leading-relaxed text-stone-600">{intg.note}</p>
              </div>
            </Reveal>
          ))}
        </div>
      </div>
    </section>
  )
}

export function ComparisonSection({
  navigate,
  openDemo,
}: {
  navigate?: (to: string) => void
  openDemo?: () => void
} = {}) {
  const rows = [
    { feature: "Module-based pricing (pay per module)", workzen: "Yes", others: "Bundled tiers only" },
    { feature: "Free plan (up to 10 employees)", workzen: "Yes, forever", others: "Trial only (7-14 days)" },
    { feature: "Indian payroll (EPF/ESI/PT/TDS)", workzen: "Versioned rules", others: "Hardcoded rates" },
    { feature: "Professional Tax state slabs", workzen: "Configurable", others: "Varies by vendor" },
    { feature: "Half-day LOP", workzen: "0.5 day supported", others: "Varies by vendor" },
    { feature: "Tenant isolation", workzen: "Subdomain + RBAC", others: "Varies by deployment" },
    { feature: "Mobile GPS attendance", workzen: "Yes", others: "Limited/extra cost" },
    { feature: "Employee self-service (mobile)", workzen: "Yes", others: "Web only or paid" },
    { feature: "Audit trail (immutable)", workzen: "Yes", others: "Limited" },
    { feature: "Open API (/api/v1)", workzen: "Yes", others: "Paid add-on" },
    { feature: "OTP login (email/SMS auto-detect)", workzen: "Yes", others: "Password only" },
    { feature: "Versioned statutory rules", workzen: "Yes", others: "No" },
  ]
  return (
    <section id="compare" aria-labelledby="compare-heading" className="scroll-mt-20 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="compare-heading"
          title="Why teams choose WorkZenHR"
          description="A practical checklist for comparing Indian HRMS platforms: pricing model, payroll rules, attendance detail, tenant isolation and data export."
        />
        <div className="mt-10 hidden overflow-hidden rounded-xl border border-stone-200 bg-white md:block">
          <table className="w-full text-left text-sm">
            <thead>
              <tr className="border-b border-stone-200 bg-stone-50">
                <th className="px-5 py-3.5 text-xs font-semibold text-stone-600">Feature</th>
                <th className="px-5 py-3.5 text-xs font-semibold text-emerald-800">WorkZenHR</th>
                <th className="px-5 py-3.5 text-xs font-semibold text-stone-600">Typical HRMS</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {rows.map((r) => (
                <tr key={r.feature} className="bg-white">
                  <td className="px-5 py-3 text-stone-700">{r.feature}</td>
                  <td className="px-5 py-3 font-medium text-emerald-800">
                    <span className="inline-flex items-center gap-1.5">
                      <Check className="h-3.5 w-3.5" aria-hidden />{r.workzen}
                    </span>
                  </td>
                  <td className="px-5 py-3 text-stone-500">{r.others}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {/* Mobile: stacked comparison cards instead of a clipped table */}
        <div className="mt-10 space-y-3 md:hidden">
          {rows.map((r) => (
            <div key={r.feature} className="rounded-lg border border-stone-200 bg-white p-4">
              <p className="text-sm font-semibold text-stone-900">{r.feature}</p>
              <div className="mt-3 grid grid-cols-2 gap-3 text-xs">
                <div className="rounded-md bg-emerald-50 p-2.5">
                  <p className="font-semibold text-emerald-800">WorkZenHR</p>
                  <p className="mt-1 font-medium text-emerald-900">{r.workzen}</p>
                </div>
                <div className="rounded-md bg-stone-50 p-2.5">
                  <p className="font-semibold text-stone-600">Typical HRMS</p>
                  <p className="mt-1 text-stone-600">{r.others}</p>
                </div>
              </div>
            </div>
          ))}
        </div>

        <p className="mt-4 text-xs text-stone-500">
          Use this as a checklist when evaluating vendors. Availability and pricing change; confirm details directly with each provider.
        </p>

        {navigate && (
          <div className="mt-14 flex flex-col items-start justify-between gap-4 rounded-2xl bg-[#101B16] px-6 py-8 text-white sm:flex-row sm:items-center sm:px-10">
            <div>
              <h2 className="text-lg font-semibold text-white">Not sure which plan fits your team?</h2>
              <p className="mt-1 text-sm text-emerald-50/90">
                Bring your headcount and payroll flow to a 15-minute walkthrough, or start free right now.
              </p>
            </div>
            <div className="flex shrink-0 items-center gap-3">
              {openDemo && (
                <Button
                  type="button"
                  variant="outline"
                  onClick={openDemo}
                  className="border-white/30 bg-transparent text-white hover:bg-white/10 hover:text-white"
                >
                  Request a demo
                </Button>
              )}
              <Button
                type="button"
                onClick={() => navigate("/signup?plan=STARTER")}
                className="bg-white font-semibold text-emerald-900 hover:bg-emerald-50"
              >
                Create free workspace
              </Button>
            </div>
          </div>
        )}
      </div>
    </section>
  )
}