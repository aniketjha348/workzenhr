import { ArrowRight, Check, MapPin, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { HeroPreview } from "./hero-preview"
import { SectionHeading } from "./section-heading"
import { LARGE_FEATURES, MEDIUM_FEATURES } from "./data-features"
import { STATS, SEGMENTS, TRUST_MARKERS } from "./data-navigation"

type HomeSectionsProps = {
  navigate: (to: string) => void
  openDemo: () => void
}

export function HomeHero({ navigate, openDemo }: HomeSectionsProps) {
  return (
    <section aria-labelledby="hero-heading" className="relative overflow-hidden pt-10 pb-16 sm:pt-14 sm:pb-20">
      {/* Signature emerald mesh + dot-grid texture - the older hero look, restored. */}
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10 overflow-hidden">
        <div className="absolute left-1/2 top-[-260px] h-[520px] w-[960px] max-w-full -translate-x-1/2 rounded-full bg-emerald-300/40 blur-[120px]" />
        <div className="absolute right-[-160px] top-[120px] h-[400px] w-[400px] rounded-full bg-teal-200/50 blur-[110px]" />
        <div className="absolute left-1/2 top-[340px] h-[520px] w-[980px] max-w-full -translate-x-1/2 rounded-full bg-emerald-300/45 blur-[130px]" />
        <div
          className="absolute inset-x-0 top-0 h-[820px] opacity-[0.45]"
          style={{
            backgroundImage: "radial-gradient(circle at 1px 1px, rgba(5, 150, 105, 0.18) 1px, transparent 0)",
            backgroundSize: "24px 24px",
            maskImage: "radial-gradient(ellipse 90% 70% at 50% 0%, black 30%, transparent 100%)",
            WebkitMaskImage: "radial-gradient(ellipse 90% 70% at 50% 0%, black 30%, transparent 100%)",
          }}
        />
      </div>

      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal className="mx-auto max-w-3xl text-center">
          {/* Badge */}
          <span className="inline-flex items-center gap-2 rounded-full border border-emerald-200 bg-emerald-50 px-3.5 py-1 text-xs font-medium text-emerald-800 shadow-sm">
            <MapPin className="h-3.5 w-3.5 text-emerald-700" />
            Built for Indian companies · Multi-tenant by design
          </span>

          {/* Headline */}
          <h1
            id="hero-heading"
            className="mt-6 text-balance text-4xl font-semibold tracking-tight text-stone-900 sm:text-5xl lg:text-6xl lg:leading-[1.08]"
          >
            HR, payroll and people ops{" "}
            <span className="bg-gradient-to-r from-emerald-600 to-teal-500 bg-clip-text text-transparent">
              for Indian companies.
            </span>
          </h1>

          {/* Subtitle */}
          <p className="mx-auto mt-6 max-w-2xl text-pretty text-base leading-relaxed text-stone-600 sm:text-lg">
            Manage employee records, attendance, leave and Indian payroll in one place. WorkZenHR
            calculates EPF, ESI, professional tax and TDS with versioned rules, then gives every
            employee a mobile app for punches, leave requests and payslips.
          </p>

          {/* Dual CTAs */}
          <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
            <Button
              size="lg"
              className="h-11 rounded-lg bg-emerald-700 px-6 text-[15px] font-medium shadow-md shadow-emerald-900/10 hover:bg-emerald-800"
              onClick={() => navigate("/signup")}
            >
              Start free <ArrowRight className="ml-2 h-4 w-4" />
            </Button>
            <Button
              size="lg"
              variant="outline"
              className="h-11 rounded-lg border-stone-300 px-6 text-[15px] font-medium text-stone-700 hover:bg-stone-50 shadow-sm"
              onClick={openDemo}
            >
              <Video className="mr-2 h-4 w-4 text-emerald-700" />
              Book a live demo
            </Button>
          </div>

          {/* Trust Markers */}
          <div className="mt-5 flex flex-wrap items-center justify-center gap-x-4 gap-y-2 text-xs text-stone-500">
            {TRUST_MARKERS.map((marker, i) => (
              <span key={marker} className="inline-flex items-center gap-1.5">
                {i > 0 && <span className="text-stone-300">·</span>}
                <Check className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
                {marker}
              </span>
            ))}
          </div>

          {/* Stats Bar */}
          <div className="mt-10 grid grid-cols-2 gap-3 border-y border-stone-200/80 py-4 sm:grid-cols-4">
            {STATS.map((s) => (
              <div key={s.label} className="text-center">
                <p className="text-2xl font-bold tracking-tight text-emerald-800">{s.value}</p>
                <p className="mt-0.5 text-xs text-stone-500">{s.label}</p>
              </div>
            ))}
          </div>
        </Reveal>

        <div className="mt-10 sm:mt-12 lg:mt-14 lg:[perspective:1600px]">
          <Reveal delayMs={100} className="relative mx-auto w-full max-w-5xl">
            <div aria-hidden="true" className="pointer-events-none absolute -inset-x-8 -top-8 -bottom-10 rounded-[2.5rem] bg-gradient-to-tr from-emerald-400/40 via-emerald-300/45 to-teal-400/35 blur-3xl opacity-90" />
            <div aria-hidden="true" className="pointer-events-none absolute left-1/2 top-1/2 h-[340px] w-[720px] -translate-x-1/2 -translate-y-1/2 rounded-full bg-emerald-500/20 blur-[80px]" />
            <div className="relative lg:[transform:rotateX(5deg)] lg:transform-3d">
              <HeroPreview />
            </div>
          </Reveal>
        </div>
      </div>
    </section>
  )
}

export function PositioningBand() {
  return (
    <section aria-label="Who WorkZen is built for" className="border-y border-stone-100 bg-stone-50/70 py-10 sm:py-12">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal>
          <p className="text-center text-xs font-semibold uppercase tracking-[0.18em] text-stone-500">
            Purpose-built for teams across
          </p>
          <ul className="mt-6 flex flex-wrap items-center justify-center gap-3">
            {SEGMENTS.map((seg) => (
              <li key={seg.label}>
                <span className="inline-flex items-center gap-2 rounded-full border border-stone-200 bg-white px-4 py-1.5 text-xs font-medium text-stone-700 shadow-sm transition-colors hover:border-emerald-300">
                  <seg.icon className="h-3.5 w-3.5 text-emerald-700" strokeWidth={2} />
                  {seg.label}
                </span>
              </li>
            ))}
          </ul>
        </Reveal>
      </div>
    </section>
  )
}

export function HomeFeatures({ navigate }: { navigate: (to: string) => void }) {
  return (
    <section aria-label="Product highlights" className="py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          eyebrow="Product"
          title="See the work before you pay anyone"
          description="Start with employee records, attendance and leave. Add payroll when you need it, then recruitment and performance as the team grows. Every module shares the same employee record and permissions."
        />
        <div className="mt-10 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
          {[...LARGE_FEATURES, ...MEDIUM_FEATURES].slice(0, 4).map((feat) => (
            <div key={feat.title} className="rounded-lg border border-stone-200 bg-white p-6 transition-colors hover:border-emerald-300">
              <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                <feat.icon className="h-5 w-5" />
              </span>
              <h3 className="mt-4 text-base font-semibold tracking-tight text-stone-900">{feat.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-stone-600">{feat.desc}</p>
            </div>
          ))}
        </div>
        <div className="mt-8 flex justify-center">
          <Button variant="outline" className="border-stone-300 text-stone-700 hover:bg-stone-50" onClick={() => navigate("/features")}>
            See all features with screenshots <ArrowRight className="ml-2 h-4 w-4" />
          </Button>
        </div>
      </div>
    </section>
  )
}
