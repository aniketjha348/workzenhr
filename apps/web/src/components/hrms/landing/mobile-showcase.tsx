import { CheckCircle2 } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"

const MOBILE_HIGHLIGHTS = [
  "GPS check-in and check-out from any device — location captured, not just IP",
  "Apply for leave and see manager approval or rejection in real time",
  "Download monthly payslips showing EPF, ESIC, PT, and TDS line by line",
  "Company announcements and holiday calendar — no group chats needed",
] as const

export function MobileShowcaseSection({ navigate }: { navigate: (to: string) => void }) {
  return (
    <section aria-labelledby="mobile-showcase-heading" className="border-t border-stone-200 bg-white py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal className="grid items-center gap-10 lg:grid-cols-12">
          <div className="lg:col-span-6">
            <h2
              id="mobile-showcase-heading"
              className="text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl"
            >
              Employee self-service, on any device
            </h2>
            <p className="mt-4 text-base leading-relaxed text-stone-600">
              Employees check attendance, leave balances, and payslips themselves on the app.
              HR gets fewer interruptions; employees get answers in seconds.
            </p>

            <ul className="mt-6 space-y-3">
              {MOBILE_HIGHLIGHTS.map((item) => (
                <li key={item} className="flex items-start gap-2.5 text-sm text-stone-700">
                  <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                  <span>{item}</span>
                </li>
              ))}
            </ul>

            <div className="mt-8 flex flex-wrap items-center gap-4">
              <Button
                className="bg-emerald-800 text-white hover:bg-emerald-900"
                onClick={() => navigate("/signup?plan=STARTER")}
              >
                Create free workspace
              </Button>
              <span className="text-xs text-stone-500">
                Included on all plans · iOS and Android
              </span>
            </div>
          </div>

          <div className="flex justify-center lg:col-span-6">
            <div className="relative w-full max-w-[300px] overflow-hidden rounded-[2rem] border-4 border-emerald-900 bg-white shadow-xl shadow-emerald-950/15">
              <div className="flex items-center justify-between border-b border-stone-100 bg-stone-50 px-5 py-2.5 text-[11px] font-medium text-stone-600">
                <span>WorkZenHR ESS</span>
                <span className="flex items-center gap-1 text-emerald-700">
                  <span className="inline-block h-1.5 w-1.5 rounded-full bg-emerald-500" />
                  Sample screenshot
                </span>
              </div>
              <img
                src="/screens/audit-ess-dash-mobile.png"
                alt="WorkZenHR mobile app showing attendance check-in, leave balances, and payslips"
                width={300}
                height={600}
                loading="lazy"
                className="block w-full object-contain object-top"
              />
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  )
}
