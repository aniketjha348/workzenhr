import { Check, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"

export function FullComplianceSection({ openDemo }: { openDemo: () => void }) {
  return (
    <section id="compliance" aria-labelledby="compliance-heading" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-20 sm:px-6">
      <Reveal className="grid items-start gap-12 lg:grid-cols-12">
        <div className="lg:col-span-5">
          <p className="text-xs font-semibold uppercase tracking-[0.18em] text-emerald-700">
            Statutory Engine
          </p>
          <h2 id="compliance-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">
            Indian statutory payroll, versioned like source code
          </h2>
          <p className="mt-4 text-stone-600 leading-relaxed">
            EPF, ESIC, professional tax, TDS, gratuity and LWF are configuration, never hardcoded rates.
            Every payroll run traces back to the exact statutory rule set in force — ensuring 100% audit-readiness.
          </p>
          <ul className="mt-7 space-y-3">
            {[
              "Statutory components are managed as versioned configuration, with each run recording the applied rule set.",
              "Loss of pay (LOP) proration, mid-month joinings, §87A tax rebate and surcharge calculated automatically.",
              "Employer contributions (EPS, EDLI, gratuity provision) recorded as CTC cost separate from employee deductions.",
            ].map((item) => (
              <li key={item} className="flex items-start gap-3 text-sm text-stone-700">
                <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                  <Check className="h-3 w-3" aria-hidden="true" />
                </span>
                <span>{item}</span>
              </li>
            ))}
          </ul>
          <div className="mt-6">
            <Button asChild variant="outline" className="border-stone-300 text-stone-700 hover:bg-stone-50">
              <button type="button" onClick={openDemo}><Video className="mr-2 h-4 w-4 text-emerald-700" />Book a live demo</button>
            </Button>
          </div>
          <div className="mt-7 flex flex-wrap gap-2">
            {[["EPF", "12% + 12%"], ["ESIC", "0.75% + 3.25%"], ["PT", "State slabs"], ["TDS", "New/Old Regimes"], ["Gratuity", "4.81%"]].map(([k, v]) => (
              <span key={k} className="rounded-full bg-stone-100 px-3 py-1 text-xs text-stone-600">
                <span className="font-semibold text-stone-800">{k}</span> · {v}
              </span>
            ))}
          </div>
        </div>

        <div className="grid gap-4 sm:grid-cols-2 lg:col-span-7">
          {["EPF", "ESIC", "Professional tax", "TDS", "Gratuity", "LWF"].map((label) => (
            <div key={label} className="rounded-lg border border-stone-200 bg-white p-6">
              <p className="text-sm font-semibold text-stone-900">{label}</p>
              <p className="mt-2 text-sm text-stone-600">Versioned configuration with run-level traceability.</p>
            </div>
          ))}
        </div>
      </Reveal>
    </section>
  )
}
