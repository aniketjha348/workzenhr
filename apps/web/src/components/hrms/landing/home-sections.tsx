import {
  ArrowRight,
  Factory,
  HeartPulse,
  Laptop,
  LockKeyhole,
  ShoppingBag,
  Video,
} from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { SectionHeading } from "./section-heading"
import { LARGE_FEATURES, MEDIUM_FEATURES } from "./data-features"
import { scrollToSection } from "./scroll"

type HomeSectionsProps = {
  navigate: (to: string) => void
  openDemo: () => void
}

export function HomeHero({ navigate, openDemo }: HomeSectionsProps) {
  return (
    <section aria-labelledby="hero-heading" className="marketing-hero relative overflow-x-hidden bg-gradient-to-b from-[#f7f6f1] via-[#e9f8ef]/55 to-[#f7f6f1] pt-12 pb-16 sm:pt-20 sm:pb-24">
      <div aria-hidden="true" className="marketing-orb pointer-events-none absolute -top-36 right-[-8rem] h-[30rem] w-[30rem] rounded-full bg-emerald-300/25 blur-3xl" />
      <div aria-hidden="true" className="marketing-orb pointer-events-none absolute top-44 -left-32 h-[22rem] w-[22rem] rounded-full bg-teal-200/20 blur-3xl" />
      <div className="relative mx-auto max-w-6xl px-4 sm:px-6">
        <div className="mx-auto max-w-3xl text-center">
          <span className="glass-chip inline-flex items-center gap-2 rounded-full px-3.5 py-1.5 text-xs font-medium text-emerald-900 shadow-sm">
            <span className="relative flex h-2 w-2">
              <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-emerald-500 opacity-60" />
              <span className="relative inline-flex h-2 w-2 rounded-full bg-emerald-600" />
            </span>
            Attendance → payroll, without Excel
          </span>
          <h1
            id="hero-heading"
            className="mt-6 text-balance text-4xl font-semibold tracking-tight text-stone-900 sm:text-5xl lg:text-[58px] lg:leading-[1.05]"
          >
            One punch. One payslip. Zero spreadsheet tax.
          </h1>

          <p className="mx-auto mt-5 max-w-2xl text-pretty text-base leading-relaxed text-stone-600 sm:text-lg">
            Attendance, leave and Indian payroll in one calm workspace. Versioned EPF, ESIC,
            professional tax and TDS rules turn verified punches into payslips your finance team can audit.
          </p>

          <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
            <Button
              size="lg"
              className="marketing-cta marketing-primary h-12 w-full rounded-full px-7 text-[15px] font-medium shadow-[0_12px_28px_-10px_rgba(32,95,80,0.55)] sm:w-auto"
              onClick={() => navigate("/signup?plan=STARTER")}
            >
              Create your workspace <ArrowRight className="ml-2 h-4 w-4" />
            </Button>
            <Button
              size="lg"
              variant="outline"
              className="marketing-cta h-12 w-full rounded-full border-[#dcd9ce] bg-white/90 px-7 text-[15px] font-medium text-[#171816] shadow-xs hover:bg-[#e9f8ef] sm:w-auto"
              onClick={openDemo}
            >
              <Video className="mr-2 h-4 w-4 text-emerald-800" />
              Book a Demo
            </Button>
          </div>

          <div className="mt-6 flex flex-wrap items-center justify-center gap-x-6 gap-y-2 text-xs text-stone-600">
            <span className="inline-flex items-center gap-1.5">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" aria-hidden="true" />
              Free forever up to 10 employees
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" aria-hidden="true" />
              EPF · ESIC · PT · TDS ready
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" aria-hidden="true" />
              No credit card required
            </span>
          </div>
        </div>

        <div className="mt-12 sm:mt-14">
          <Reveal delayMs={80} className="relative mx-auto w-full max-w-5xl">
            <div className="glass-panel relative overflow-hidden rounded-3xl p-2 sm:p-3.5">
              <div className="relative overflow-hidden rounded-2xl border border-stone-200/80 bg-white shadow-[0_28px_70px_-24px_rgba(6,78,59,0.28)]">
                <div className="flex items-center gap-3 border-b border-stone-100 bg-stone-50/90 px-4 py-2.5">
                  <div className="flex items-center gap-1.5" aria-hidden="true">
                    <span className="h-2.5 w-2.5 rounded-full bg-rose-400" />
                    <span className="h-2.5 w-2.5 rounded-full bg-amber-400" />
                    <span className="h-2.5 w-2.5 rounded-full bg-emerald-500" />
                  </div>
                  <span className="mx-auto rounded-full bg-white px-3 py-0.5 font-mono text-[11px] text-stone-500 ring-1 ring-stone-200/70">acme.workzenhr.in/dashboard</span>
                  <span className="hidden rounded-full bg-emerald-50 px-2 py-0.5 text-[10px] font-medium text-emerald-800 ring-1 ring-emerald-700/15 sm:block">Live workspace</span>
                </div>
                <img
                  src="/screens/audit-payrolladmin-dash.png"
                  alt="WorkZenHR admin dashboard showing employees, attendance, department distribution, leave approvals and payroll modules with sample data"
                  width={1440}
                  height={900}
                  className="block max-h-[560px] w-full object-contain object-top"
                />
              </div>
            </div>
          </Reveal>
        </div>
      </div>
    </section>
  )
}

const SEGMENTS = [
  { label: "IT services", icon: Laptop },
  { label: "Manufacturing", icon: Factory },
  { label: "Retail & E-comm", icon: ShoppingBag },
  { label: "Healthcare", icon: HeartPulse },
] as const

export function PositioningBand() {
  return (
    <section aria-label="Who WorkZen is built for" className="border-y border-[#e9e7df] py-10 sm:py-12">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="mx-auto flex max-w-2xl flex-col items-center text-center">
          <p className="text-xs font-semibold uppercase tracking-[0.14em] text-[#205f50]">Built for Indian teams</p>
          <p className="mt-1.5 text-sm leading-relaxed text-[#77776f]">
            One connected workspace for very different kinds of work.
          </p>
          <div className="glass-chip mt-3 inline-flex w-fit items-center gap-2 rounded-full px-3.5 py-1.5 text-xs font-medium text-[#171816]">
            <LockKeyhole className="h-3.5 w-3.5 shrink-0 text-[#205f50]" aria-hidden="true" />
            Multi-tenant · Private workspace per org
          </div>
        </div>

        <div className="mt-7 grid grid-cols-2 gap-3 lg:grid-cols-4">
          {SEGMENTS.map(({ label, icon: Icon }) => (
            <div key={label} className="bento-card flex min-w-0 items-center justify-center gap-3 px-4 py-3.5">
              <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-[#e9f8ef] text-[#205f50]">
                <Icon className="h-4 w-4" aria-hidden="true" />
              </span>
              <span className="truncate text-sm font-medium text-[#171816]">{label}</span>
            </div>
          ))}
        </div>
      </div>
    </section>
  )
}

export function HomeFeatures() {
  return (
    <section aria-label="Product highlights" className="py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="flex flex-col gap-6 sm:flex-row sm:items-end sm:justify-between">
          <SectionHeading
            title="Attendance, payroll and people ops in one place."
            description="Keep employee records, attendance and leave together. Add payroll, hiring and reviews as your team grows."
          />
          <Button
            variant="outline"
            className="w-fit shrink-0 border-stone-300 text-stone-700 hover:bg-stone-50"
            onClick={() => scrollToSection("features")}
          >
            Explore all modules
          </Button>
        </div>

        <div className="mt-12 grid gap-4 sm:grid-cols-2">
          {[...LARGE_FEATURES, ...MEDIUM_FEATURES].slice(0, 4).map((feat, i) => (
            <div key={feat.title} className={i === 0 ? "bento-card bento-card-glass p-6" : "bento-card p-6"}>
              <div className="flex items-center gap-3">
                <feat.icon className="h-5 w-5 text-emerald-800" />
                <h3 className="text-base font-semibold tracking-tight text-stone-900">{feat.title}</h3>
              </div>
              <p className="mt-2.5 max-w-lg text-sm leading-relaxed text-stone-600">{feat.desc}</p>
            </div>
          ))}
        </div>
      </div>
    </section>
  )
}
