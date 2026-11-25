import { ArrowRight } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"

export function FinalCta({ navigate }: { navigate: (to: string) => void }) {
  return (
    <section aria-labelledby="final-cta-heading" className="py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal>
          <div className="relative overflow-hidden rounded-3xl bg-gradient-to-br from-emerald-600 to-teal-700 px-6 py-16 text-center text-white shadow-xl shadow-emerald-950/15 sm:px-12 sm:py-20">
            {/* Ensō circular watermark rings */}
            <svg
              aria-hidden="true"
              className="pointer-events-none absolute -right-36 -top-40 h-[520px] w-[520px] text-white/[0.08]"
              fill="none"
            >
              {[70, 130, 190, 250, 310].map((radius) => (
                <circle key={radius} cx="260" cy="260" r={radius} stroke="currentColor" strokeWidth="1.5" />
              ))}
            </svg>

            {/* Ambient glow behind the CTA copy */}
            <div aria-hidden="true" className="pointer-events-none absolute -bottom-32 -left-24 h-72 w-72 rounded-full bg-emerald-300/20 blur-3xl" />

            <h2
              id="final-cta-heading"
              className="relative mx-auto max-w-2xl text-balance text-3xl font-semibold tracking-tight text-white sm:text-4xl"
            >
              See your payroll run before you commit
            </h2>
            <p className="relative mx-auto mt-4 max-w-xl text-pretty text-sm leading-relaxed text-emerald-50/90 sm:text-base">
              Create a workspace, invite your team and try a full payroll cycle with sample data. If it does not fit, stay on the free plan.
            </p>

            <div className="relative mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Button
                size="lg"
                className="h-11 rounded-md bg-white px-7 text-[15px] font-semibold text-emerald-800 hover:bg-emerald-50"
                onClick={() => navigate("/signup")}
              >
                Start free trial <ArrowRight className="ml-2 h-4 w-4" />
              </Button>
              <Button
                size="lg"
                variant="outline"
                className="h-11 rounded-md border-white/30 bg-transparent px-7 text-[15px] text-white hover:bg-white/10 hover:text-white"
                onClick={() => navigate("/features")}
              >
                Explore features
              </Button>
            </div>

            <p className="relative mt-5 text-xs text-emerald-100/80">
14-day full-product trial · No credit card required · Free forever for up to 10 employees
            </p>
          </div>
        </Reveal>
      </div>
    </section>
  )
}
