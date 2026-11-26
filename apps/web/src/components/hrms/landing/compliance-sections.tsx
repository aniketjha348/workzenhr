import { Check, Lock, Scale, ShieldCheck, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { SectionHeading } from "./section-heading"

const COMPLIANCE_ITEMS = [
  {
    title: "EPF & EPS",
    badge: "12% + 12%",
    desc: "12% employee deduction on basic capped at ₹15,000, with employer split across EPS (8.33%), EDLI (0.5%), admin (0.5%), and EPF.",
  },
  {
    title: "ESIC",
    badge: "0.75% + 3.25%",
    desc: "Automatic ₹21,000 full-wage eligibility check with 0.75% employee and 3.25% employer contributions prorated on earned gross.",
  },
  {
    title: "Professional Tax",
    badge: "State slabs",
    desc: "Pre-configured state slab tables for Karnataka, Maharashtra (including ₹300 February override), West Bengal, and more.",
  },
  {
    title: "TDS (FY 2026-27)",
    badge: "New & Old",
    desc: "Full-year tax projection with §87A ₹12L rebate under the New Regime, 80C/standard deduction under Old Regime, 4% cess, and marginal relief.",
  },
  {
    title: "Gratuity Provisioning",
    badge: "4.81% basic",
    desc: "Monthly accrual provisioned at 15/26 ÷ 12 of basic salary so your CTC cost and liabilities stay accurate all year.",
  },
  {
    title: "LWF & Audit Trail",
    badge: "Versioned",
    desc: "Labour Welfare Fund deductions and effective-dated rule snapshots ensure historical payslips never drift when laws update.",
  },
] as const

const GUARANTEES = [
  {
    icon: ShieldCheck,
    title: "Effective-dated rule sets",
    desc: "Every payroll run locks the exact statutory version in force, so historical payslips stay reproducible from the stored rule snapshot.",
  },
  {
    icon: Scale,
    title: "Automatic proration & LOP",
    desc: "Loss of pay, half-day LOP, and mid-month joinings or exits adjust earned gross and statutory ceilings automatically.",
  },
  {
    icon: Check,
    title: "CTC vs deduction separation",
    desc: "Employer contributions (EPS, EDLI, employer ESI, gratuity provision) are tracked separately from employee take-home deductions.",
  },
] as const

export function FullComplianceSection({
  navigate,
  openDemo,
}: {
  navigate?: (to: string) => void
  openDemo: () => void
}) {
  return (
    <section id="compliance" aria-labelledby="compliance-heading" className="scroll-mt-20 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        {/* Centered Hero Header */}
        <div className="mx-auto max-w-3xl text-center">
          <SectionHeading
            id="compliance-heading"
            align="center"
            title="Indian statutory payroll, versioned with a full audit trail"
            description="EPF, ESIC, professional tax, TDS, gratuity and LWF are managed as configuration — never hardcoded rates. Every payroll run traces back to the exact rule set in force."
          />
          <div className="mt-7 flex flex-col items-center justify-center gap-3 sm:flex-row">
            {navigate && (
              <Button
                type="button"
                size="lg"
                onClick={() => navigate("/signup?plan=STARTER")}
                className="h-11 bg-emerald-800 px-6 text-[15px] font-medium text-white hover:bg-emerald-900"
              >
                Create free workspace
              </Button>
            )}
            <Button
              type="button"
              size="lg"
              variant="outline"
              onClick={openDemo}
              className="h-11 border-stone-300 bg-white px-6 text-[15px] text-stone-700 hover:bg-stone-50"
            >
              <Video className="mr-2 h-4 w-4 text-emerald-800" />
              Request a demo
            </Button>
          </div>
        </div>

        {/* Browser-Framed Statutory Rules Preview */}
        <div className="relative mt-12">

          <div className="relative overflow-hidden rounded-2xl border border-stone-200 bg-white shadow-[0_24px_60px_-24px_rgba(6,78,59,0.2)]">
            <div className="flex items-center gap-3 border-b border-stone-100 bg-stone-50/80 px-4 py-2.5">
              <div className="flex items-center gap-1.5">
                <span className="h-2.5 w-2.5 rounded-full bg-rose-400" />
                <span className="h-2.5 w-2.5 rounded-full bg-amber-400" />
                <span className="h-2.5 w-2.5 rounded-full bg-emerald-500" />
              </div>
              <div className="mx-auto flex items-center gap-1.5 rounded border border-stone-200 bg-white px-3 py-0.5">
                <Lock className="h-3 w-3 text-emerald-800" />
                <span className="font-mono text-[11px] text-stone-500">acme.workzenhr.in/payroll/rules</span>
              </div>
              <div className="hidden w-10 sm:block" aria-hidden="true" />
            </div>
            <img
              src="/screens/audit-payroll-rules.png"
              alt="WorkZenHR versioned statutory rules showing EPF, ESIC, PT, TDS and Gratuity configuration"
              width={1280}
              height={720}
              loading="lazy"
              className="block max-h-[520px] w-full object-contain object-top"
            />
          </div>
        </div>

        {/* 6 Statutory Components Ledger Grid */}
        <div className="mt-16">
          <div className="max-w-2xl">
            <h2 className="text-xl font-semibold tracking-tight text-stone-900 sm:text-2xl">
              Six statutory engines, configured per tenant
            </h2>
            <p className="mt-1.5 text-sm text-stone-600">
              Defaults are pre-loaded for Indian FY 2026-27 rules and remain editable by your payroll admin. Verify rates against the latest EPFO/ESIC circulars before each payroll run.
            </p>
          </div>

          <div className="mt-8 grid gap-x-12 gap-y-8 sm:grid-cols-2 lg:grid-cols-3">
            {COMPLIANCE_ITEMS.map((item) => (
              <div key={item.title} className="border-t border-stone-200 pt-5">
                <div className="flex items-baseline justify-between gap-2">
                  <h3 className="text-base font-semibold text-stone-900">{item.title}</h3>
                  <span className="font-mono text-xs font-medium text-emerald-800">
                    {item.badge}
                  </span>
                </div>
                <p className="mt-2.5 text-sm leading-relaxed text-stone-600">{item.desc}</p>
              </div>
            ))}
          </div>
        </div>

        {/* Auditability controls */}
        <div className="mt-16 border-t border-stone-200 pt-12">
          <div className="grid gap-8 sm:grid-cols-3">
            {GUARANTEES.map((g) => (
              <div key={g.title} className="border-t border-stone-200 pt-5">
                <g.icon className="h-5 w-5 text-emerald-800" />
                <h3 className="mt-3 text-sm font-semibold text-stone-900">{g.title}</h3>
                <p className="mt-1.5 text-xs leading-relaxed text-stone-600">{g.desc}</p>
              </div>
            ))}
          </div>
        </div>

        {/* Green Closing CTA */}
        {navigate && (
          <div className="mt-14 flex flex-col items-start justify-between gap-4 rounded-2xl bg-[#101B16] px-6 py-8 text-white sm:flex-row sm:items-center sm:px-10">
            <div>
              <h2 className="text-lg font-semibold text-white">Verify your next payroll run</h2>
              <p className="mt-1 text-sm text-emerald-50/90">
                Start free for up to 10 employees or walk through a sample payroll run with our team.
              </p>
            </div>
            <div className="flex shrink-0 items-center gap-3">
              <Button
                type="button"
                variant="outline"
                onClick={() => navigate("/pricing")}
                className="border-white/30 bg-transparent text-white hover:bg-white/10 hover:text-white"
              >
                View pricing
              </Button>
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
