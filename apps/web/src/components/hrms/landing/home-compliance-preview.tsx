import { ArrowRight } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"

export function HomeCompliancePreview({ navigate }: { navigate: (to: string) => void }) {
  return (
    <section aria-labelledby="home-compliance-heading" className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
      <Reveal className="grid items-start gap-12 lg:grid-cols-12">
        <div className="lg:col-span-5">
          <p className="text-xs font-semibold uppercase tracking-[0.18em] text-emerald-700">Statutory Engine</p>
          <h2 id="home-compliance-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">
            Indian payroll, built into the core
          </h2>
          <p className="mt-4 text-stone-600 leading-relaxed">
            EPF, ESI, professional tax, TDS and gratuity are versioned rule sets, not formulas buried in code. Each payroll run records the rule version it used, so an HR manager can explain every deduction months later.
          </p>
          <div className="mt-7 flex flex-wrap gap-2">
            {["EPF 12%", "ESIC 0.75% employee", "PT slabs by state", "Old and new tax regimes"].map((chip) => (
              <span key={chip} className="rounded-full bg-stone-100 px-3 py-1 text-xs font-medium text-stone-700">{chip}</span>
            ))}
          </div>
          <div className="mt-8">
            <Button variant="outline" className="border-stone-300 text-stone-700 hover:bg-stone-50" onClick={() => navigate("/compliance")}>
              Explore compliance <ArrowRight className="ml-2 h-4 w-4" />
            </Button>
          </div>
        </div>
        <div className="grid gap-4 sm:grid-cols-2 lg:col-span-7">
          {[
            { label: "EPF", detail: "12% employee contribution with a ₹15,000 wage ceiling." },
            { label: "ESIC", detail: "Eligibility at ₹21,000 gross and 0.75% employee contribution." },
            { label: "Professional tax", detail: "State slabs with a February override where applicable." },
            { label: "TDS", detail: "Old and new regimes with rebate and cess handling." },
          ].map((item) => (
            <div key={item.label} className="rounded-lg border border-stone-200 bg-white p-6">
              <p className="text-sm font-semibold text-stone-900">{item.label}</p>
              <p className="mt-2 text-sm text-stone-600">{item.detail}</p>
            </div>
          ))}
        </div>
      </Reveal>
    </section>
  )
}
