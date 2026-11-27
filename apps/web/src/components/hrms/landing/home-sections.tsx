import { Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { HeroPreview } from "./hero-preview"
import { SectionHeading } from "./section-heading"
import { LARGE_FEATURES, MEDIUM_FEATURES } from "./data-features"

type HomeSectionsProps = {
  navigate: (to: string) => void
  openDemo: () => void
}

export function HomeHero({ navigate, openDemo }: HomeSectionsProps) {
  return (
    <section aria-labelledby="hero-heading" className="marketing-hero relative overflow-x-hidden bg-[#0b1714] pt-12 pb-16 text-white sm:pt-16 sm:pb-20">
      <div aria-hidden="true" className="marketing-orb pointer-events-none absolute -top-40 right-[-8rem] h-[34rem] w-[34rem] rounded-full bg-emerald-400/15 blur-3xl" />
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 opacity-[0.18] [background-image:radial-gradient(rgba(255,255,255,.22)_1px,transparent_1px)] [background-size:24px_24px]" />
      <div className="relative mx-auto max-w-6xl px-4 sm:px-6">
        <div className="grid items-center gap-10 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.05fr)]">
          <div className="max-w-2xl">
            <span className="inline-flex items-center gap-2 rounded-full border border-emerald-300/20 bg-white/5 px-3 py-1 text-xs font-medium text-emerald-200 backdrop-blur-sm">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
              HR · PAYROLL · MADE FOR INDIA
            </span>
            <h1
              id="hero-heading"
              className="mt-5 text-balance text-4xl font-semibold tracking-tight text-white sm:text-5xl lg:text-[56px] lg:leading-[1.06]"
            >
              One punch.
              <br /><span className="text-emerald-300">One payslip.</span>
              <br />Zero spreadsheet tax.
            </h1>

            <p className="mt-5 max-w-xl text-pretty text-base leading-relaxed text-emerald-50/75 sm:text-lg">
              Attendance, leave and Indian payroll in one calm workspace. Versioned EPF, ESIC,
              professional tax and TDS rules turn verified punches into payslips your finance team can audit.
            </p>

            <div className="mt-8 flex flex-col items-start gap-3 sm:flex-row">
              <Button
                size="lg"
                className="marketing-cta h-11 rounded-md bg-emerald-300 px-6 text-[15px] font-semibold text-emerald-950 hover:bg-emerald-200"
                onClick={() => navigate("/signup?plan=STARTER")}
              >
                Create free workspace
              </Button>
              <Button
                size="lg"
                variant="outline"
                className="marketing-cta h-11 rounded-md border-white/25 bg-white/5 px-6 text-[15px] font-medium text-white hover:bg-white/10 hover:text-white"
                onClick={openDemo}
              >
                <Video className="mr-2 h-4 w-4 text-emerald-300" />
                Book a demo
              </Button>
            </div>

            <p className="mt-4 text-xs text-emerald-100/60">
              Free forever for up to 10 employees · No credit card required
            </p>
          </div>

          <Reveal delayMs={80} className="relative w-full">
            <div className="pointer-events-none absolute -inset-4 rounded-[2rem] bg-emerald-400/10 blur-2xl" />
            <div className="relative overflow-hidden rounded-2xl shadow-[0_32px_80px_-28px_rgba(0,0,0,0.7)] ring-1 ring-white/10">
              <HeroPreview />
            </div>
          </Reveal>
        </div>
      </div>
    </section>
  )
}

const SEGMENTS = [
  "IT services",
  "Manufacturing",
  "Retail & E-comm",
  "Healthcare",
] as const

export function PositioningBand() {
  return (
    <section aria-label="Who WorkZen is built for" className="border-y border-stone-200 bg-white py-4">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="flex flex-wrap items-center gap-x-6 gap-y-2 text-xs text-stone-500">
          <span className="font-medium text-stone-700">Built for Indian teams in</span>
          {SEGMENTS.map((seg) => (
            <span key={seg} className="rounded-full border border-stone-200 bg-stone-50 px-2.5 py-0.5 text-stone-600">
              {seg}
            </span>
          ))}
          <span className="ml-auto hidden text-stone-400 sm:block">Multi-tenant · Private workspace per org</span>
        </div>
      </div>
    </section>
  )
}

export function HomeFeatures({ navigate }: { navigate: (to: string) => void }) {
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
            onClick={() => navigate("/features")}
          >
            Explore all modules
          </Button>
        </div>

        <div className="mt-12 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {[...LARGE_FEATURES, ...MEDIUM_FEATURES].slice(0, 4).map((feat, i) => (
            <div key={feat.title} className={i === 0 ? "bento-card bento-card-glass p-5 sm:col-span-2" : "bento-card p-5"}>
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
