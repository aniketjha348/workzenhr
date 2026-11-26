import { CheckCircle2, Database, FileSpreadsheet, KeyRound, Lock, ShieldCheck, Smartphone } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { SectionHeading } from "./section-heading"

const ONBOARDING_STEPS = [
  {
    step: "01",
    icon: KeyRound,
    title: "Choose your workspace address",
    desc: "Pick a dedicated URL like yourcompany.workzenhr.in and invite your HR and payroll admins.",
    meta: "Takes about 2 minutes",
  },
  {
    step: "02",
    icon: FileSpreadsheet,
    title: "Import your team",
    desc: "Upload employees from a CSV file, assign shifts and leave policies, and turn on state payroll rules.",
    meta: "Bulk CSV import included",
  },
  {
    step: "03",
    icon: Smartphone,
    title: "Run payroll and share the app",
    desc: "Review attendance, approve payroll, and let employees check in or download payslips on mobile.",
    meta: "Web plus iOS and Android",
  },
] as const

const SECURITY_PILLARS = [
  {
    icon: Database,
    title: "Separate workspace data",
    desc: "Every record is scoped to your tenant and enforced server-side on each request — other organizations cannot query your data.",
  },
  {
    icon: ShieldCheck,
    title: "Auditable rule history",
    desc: "Statutory rates are saved by effective date, so editing next year's tax rules never changes last year's payslips.",
  },
  {
    icon: Lock,
    title: "Role-based permissions",
    desc: "Control who can view salaries, approve leave, or run payroll across HR, managers, and employees.",
  },
  {
    icon: CheckCircle2,
    title: "Export everything anytime",
    desc: "Download employee profiles, attendance logs, payslips, and documents as clean CSVs whenever you need.",
  },
] as const

export function OnboardingAndTrustSection({ navigate }: { navigate: (to: string) => void }) {
  return (
    <section aria-label="How WorkZenHR works and security architecture" className="border-t border-stone-200 bg-stone-50/40 py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          title="Set up your workspace in an afternoon"
          description="Move off spreadsheets with guided CSV import and a step-by-step setup checklist."
        />

        <div className="mt-10 grid gap-8 md:grid-cols-3">
          {ONBOARDING_STEPS.map((item, i) => (
            <Reveal key={item.step} delayMs={i * 70}>
              <div className="flex h-full flex-col border-t border-stone-200 pt-5">
                <div className="flex items-center gap-2.5">
                  <item.icon className="h-4 w-4 text-emerald-800" />
                  <span className="font-mono text-xs font-medium text-emerald-800">{item.step}</span>
                </div>
                <h3 className="mt-3 text-base font-semibold tracking-tight text-stone-900">{item.title}</h3>
                <p className="mt-2 flex-1 text-sm leading-relaxed text-stone-600">{item.desc}</p>
                <p className="mt-4 text-xs text-stone-500">{item.meta}</p>
              </div>
            </Reveal>
          ))}
        </div>

        {/* Security & Data Separation Strip */}
        <div className="mt-14 rounded-2xl bg-[#101B16] p-6 text-white sm:p-8">
          <div className="flex flex-col justify-between gap-4 border-b border-white/15 pb-6 sm:flex-row sm:items-end">
            <div>
              <h3 className="text-xl font-semibold tracking-tight sm:text-2xl">
                Private to your company, by default
              </h3>
              <p className="mt-1 text-sm text-emerald-100/85">
                Every workspace keeps salary, tax, and employee data separated from other companies.
              </p>
            </div>
            <Button
              size="sm"
              className="shrink-0 bg-white font-semibold text-emerald-900 hover:bg-emerald-50"
              onClick={() => navigate("/signup?plan=STARTER")}
            >
              Create free workspace
            </Button>
          </div>

          <div className="mt-6 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
            {SECURITY_PILLARS.map((pillar) => (
              <div key={pillar.title} className="space-y-2">
                <div className="flex items-center gap-2 text-sm font-semibold text-white">
                  <pillar.icon className="h-4 w-4 shrink-0 text-emerald-300" />
                  <span>{pillar.title}</span>
                </div>
                <p className="text-xs leading-relaxed text-emerald-100/80">{pillar.desc}</p>
              </div>
            ))}
          </div>
        </div>
      </div>
    </section>
  )
}
