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
    <section aria-labelledby="hero-heading" className="marketing-hero relative overflow-x-hidden bg-stone-50/50 pt-12 pb-16 sm:pt-16 sm:pb-20">
      <div aria-hidden="true" className="marketing-orb pointer-events-none absolute -top-32 right-[-8rem] h-[28rem] w-[28rem] rounded-full bg-emerald-300/20 blur-3xl" />
      <div className="relative mx-auto max-w-6xl px-4 sm:px-6">
        <div className="mx-auto max-w-3xl text-center">
          <span className="inline-flex items-center gap-2 rounded-full border border-emerald-700/15 bg-white/80 px-3 py-1 text-xs font-medium text-emerald-800 shadow-sm backdrop-blur-sm">
            <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" />
            Attendance → payroll, without Excel
          </span>
          <h1
            id="hero-heading"
            className="mt-5 text-balance text-4xl font-semibold tracking-tight text-stone-900 sm:text-5xl lg:text-[56px] lg:leading-[1.06]"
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
              className="marketing-cta h-11 rounded-md bg-emerald-800 px-6 text-[15px] font-medium text-white hover:bg-emerald-900"
              onClick={() => navigate("/signup?plan=STARTER")}
            >
              Create free workspace
            </Button>
            <Button
              size="lg"
              variant="outline"
              className="marketing-cta h-11 rounded-md border-stone-300 bg-white px-6 text-[15px] font-medium text-stone-700 hover:bg-stone-50"
              onClick={openDemo}
            >
              <Video className="mr-2 h-4 w-4 text-emerald-800" />
              Request a demo
            </Button>
          </div>

          <p className="mt-4 text-xs text-stone-500">
            Free forever for up to 10 employees. No credit card required.
          </p>
        </div>

        <div className="mt-10 sm:mt-12">
          <Reveal delayMs={80} className="relative mx-auto w-full max-w-5xl">
            <div className="relative rounded-2xl shadow-[0_24px_60px_-24px_rgba(6,78,59,0.22)]">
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
