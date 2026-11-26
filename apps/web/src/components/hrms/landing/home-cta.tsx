import { ArrowRight, IndianRupee, ShieldCheck, Users } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"

const TRUST_CHIPS = [
  { icon: Users, text: "Free up to 10 employees" },
  { icon: IndianRupee, text: "No credit card needed" },
  { icon: ShieldCheck, text: "Your data, isolated from day one" },
] as const

export function FinalCta({ navigate }: { navigate: (to: string) => void }) {
  return (
    <section aria-labelledby="final-cta-heading" className="py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal>
          <div className="relative overflow-hidden rounded-3xl bg-[#101B16] px-6 py-16 text-center text-white sm:px-12 sm:py-20">
            {/* Ensō circular watermark rings */}
            <svg
              aria-hidden="true"
              className="pointer-events-none absolute -right-36 -top-40 h-[520px] w-[520px] text-white/[0.07]"
              fill="none"
            >
              {[60, 120, 180, 240, 300, 360].map((radius) => (
                <circle key={radius} cx="260" cy="260" r={radius} stroke="currentColor" strokeWidth="1" />
              ))}
            </svg>



            <h2
              id="final-cta-heading"
              className="relative mx-auto max-w-2xl text-balance text-3xl font-semibold tracking-tight text-white sm:text-4xl"
            >
              Start with people ops. Add payroll when you need it.
            </h2>
            <p className="relative mx-auto mt-4 max-w-xl text-pretty text-sm leading-relaxed text-emerald-50/85 sm:text-base">
              Create a workspace on the free plan, invite your team and verify attendance
              and leave on your own data. Payroll is available as a paid add-on or plan.
            </p>

            <div className="relative mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Button
                size="lg"
                className="h-11 rounded-lg bg-white px-8 text-[15px] font-semibold text-emerald-800 shadow-md shadow-emerald-950/20 hover:bg-emerald-50"
                onClick={() => navigate("/signup?plan=STARTER")}
              >
                Create free workspace <ArrowRight className="ml-2 h-4 w-4" />
              </Button>
              <Button
                size="lg"
                variant="outline"
                className="h-11 rounded-lg border-white/25 bg-white/10 px-8 text-[15px] text-white backdrop-blur-sm hover:bg-white/20 hover:text-white"
                onClick={() => navigate("/pricing")}
              >
                View pricing
              </Button>
            </div>

            {/* Trust chips */}
            <div className="relative mt-8 flex flex-wrap items-center justify-center gap-x-6 gap-y-2">
              {TRUST_CHIPS.map(({ icon: Icon, text }) => (
                <span key={text} className="flex items-center gap-1.5 text-xs text-emerald-100/80">
                  <Icon className="h-3.5 w-3.5 text-emerald-300" aria-hidden="true" />
                  {text}
                </span>
              ))}
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  )
}
