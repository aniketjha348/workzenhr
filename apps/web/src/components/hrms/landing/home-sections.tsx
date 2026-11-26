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
    <section aria-labelledby="hero-heading" className="overflow-x-hidden bg-stone-50/50 pt-12 pb-16 sm:pt-16 sm:pb-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal className="mx-auto max-w-3xl text-center">
          <h1
            id="hero-heading"
            className="text-balance text-4xl font-semibold tracking-tight text-stone-900 sm:text-5xl lg:text-[56px] lg:leading-[1.06]"
          >
            HR, payroll and people ops for Indian companies.
          </h1>

          <p className="mx-auto mt-5 max-w-2xl text-pretty text-base leading-relaxed text-stone-600 sm:text-lg">
            One workspace for employee records, attendance, leave and Indian payroll.
            EPF, ESIC, professional tax and TDS are computed with versioned rules, and every
            employee gets a mobile app for GPS punches and leave requests.
          </p>

          <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
            <Button
              size="lg"
              className="h-11 rounded-md bg-emerald-800 px-6 text-[15px] font-medium text-white hover:bg-emerald-900"
              onClick={() => navigate("/signup?plan=STARTER")}
            >
              Create free workspace
            </Button>
            <Button
              size="lg"
              variant="outline"
              className="h-11 rounded-md border-stone-300 bg-white px-6 text-[15px] font-medium text-stone-700 hover:bg-stone-50"
              onClick={openDemo}
            >
              <Video className="mr-2 h-4 w-4 text-emerald-800" />
              Request a demo
            </Button>
          </div>

          <p className="mt-4 text-xs text-stone-500">
            Free forever for up to 10 employees. No credit card required.
          </p>
        </Reveal>

        <div className="mt-10 sm:mt-12">
          <Reveal delayMs={80} className="relative mx-auto w-full max-w-5xl">
            <div
              aria-hidden="true"
              className="pointer-events-none absolute -inset-x-6 -top-6 -bottom-8 rounded-[2rem] bg-gradient-to-tr from-emerald-400/35 via-emerald-300/40 to-teal-300/30 blur-3xl"
            />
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
            title="Start with people ops. Turn on payroll when ready."
            description="Keep employee records, attendance, and leave in one place. Add payroll, hiring, and reviews as your team grows."
          />
          <Button
            variant="outline"
            className="w-fit shrink-0 border-stone-300 text-stone-700 hover:bg-stone-50"
            onClick={() => navigate("/features")}
          >
            Explore all modules
          </Button>
        </div>

        <div className="mt-12 grid gap-x-10 gap-y-8 sm:grid-cols-2">
          {[...LARGE_FEATURES, ...MEDIUM_FEATURES].slice(0, 4).map((feat) => (
            <div key={feat.title} className="border-t border-stone-200 pt-6">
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
