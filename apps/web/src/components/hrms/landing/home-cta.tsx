import Link from "next/link"
import { ArrowRight, IndianRupee, Mail, ShieldCheck, Users, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"

const TRUST_CHIPS = [
  { icon: Users, text: "Free up to 10 employees" },
  { icon: IndianRupee, text: "No credit card needed" },
  { icon: ShieldCheck, text: "Your data, isolated from day one" },
] as const

export function FinalCta({ openDemo }: { openDemo: () => void }) {
  return (
    <section aria-labelledby="final-cta-heading" className="py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal>
          <div className="glass-panel relative overflow-hidden px-6 py-16 text-center sm:px-12 sm:py-20">
            {/* Ensō circular watermark rings */}
            <svg
              aria-hidden="true"
              className="pointer-events-none absolute -right-36 -top-40 h-[520px] w-[520px] text-emerald-700/[0.06]"
              fill="none"
            >
              {[60, 120, 180, 240, 300, 360].map((radius) => (
                <circle key={radius} cx="260" cy="260" r={radius} stroke="currentColor" strokeWidth="1" />
              ))}
            </svg>



            <h2
              id="final-cta-heading"
              className="relative mx-auto max-w-2xl text-balance text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl"
            >
              Bring your entire workforce into one connected workspace.
            </h2>
            <p className="relative mx-auto mt-4 max-w-xl text-pretty text-sm leading-relaxed text-stone-600 sm:text-base">
              See how employees, attendance, leave, payroll and reports work together in WorkZenHR.
              Start free for up to 10 employees or book a guided walkthrough.
            </p>

            <div className="relative mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Link
                href="/signup?plan=STARTER"
                className="marketing-cta marketing-primary inline-flex h-11 w-full items-center justify-center rounded-full bg-[#205f50] px-8 text-[15px] font-semibold text-white hover:bg-[#174b3f] sm:w-auto"
              >
                Create your workspace <ArrowRight className="ml-2 h-4 w-4" />
              </Link>
              <Button
                size="lg"
                variant="outline"
                className="marketing-cta h-11 w-full rounded-full border-[#e9e7df] bg-white/90 px-7 text-[15px] font-medium text-[#171816] hover:bg-white sm:w-auto"
                onClick={openDemo}
              >
                <Video className="mr-2 h-4 w-4 text-emerald-800" /> Book a Demo
              </Button>
              <a
                href="mailto:support@workzenhr.in?subject=WorkZenHR%20sales%20enquiry"
                className="inline-flex h-11 items-center justify-center rounded-full px-4 text-sm font-medium text-stone-700 hover:text-emerald-800"
              >
                <Mail className="mr-1.5 h-4 w-4" /> Contact Sales
              </a>
            </div>

            {/* Trust chips */}
            <div className="relative mt-8 flex flex-wrap items-center justify-center gap-x-6 gap-y-2">
              {TRUST_CHIPS.map(({ icon: Icon, text }) => (
                <span key={text} className="flex items-center gap-1.5 text-xs text-stone-600">
                  <Icon className="h-3.5 w-3.5 text-emerald-700" aria-hidden="true" />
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
