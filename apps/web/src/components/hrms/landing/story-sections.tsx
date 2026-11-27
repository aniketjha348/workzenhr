import {
  ArrowRight,
  BarChart3,
  CalendarDays,
  Check,
  ClipboardCheck,
  Clock3,
  FileSpreadsheet,
  LockKeyhole,
  ReceiptText,
  ScanEye,
  ShieldCheck,
  Sparkles,
  Users,
  Wallet,
} from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { SectionHeading } from "./section-heading"

const PROBLEMS = [
  {
    icon: FileSpreadsheet,
    title: "Records scattered across files",
    desc: "Employee details live in spreadsheets, chat threads and personal folders. Nobody knows which copy is current.",
  },
  {
    icon: Clock3,
    title: "Attendance turns into cleanup",
    desc: "Missed punches, late marks and shift exceptions are reconciled by hand before payroll can even begin.",
  },
  {
    icon: ClipboardCheck,
    title: "Approvals lose their trail",
    desc: "Leave and correction requests move through messages instead of a single, auditable workflow.",
  },
  {
    icon: Wallet,
    title: "Payroll depends on guesswork",
    desc: "Statutory rules, LOP and changing employee data are stitched together at month end.",
  },
] as const

const WORKFLOW = [
  { icon: Users, label: "Onboard", desc: "Add employees and org structure" },
  { icon: Clock3, label: "Attendance", desc: "Capture punches and shifts" },
  { icon: CalendarDays, label: "Leave", desc: "Approve requests and balances" },
  { icon: ReceiptText, label: "Payroll", desc: "Apply rules and generate payslips" },
  { icon: BarChart3, label: "Reports", desc: "Export what finance needs" },
] as const

const PROOF_POINTS = [
  {
    icon: ShieldCheck,
    title: "Permissions are enforced on the server",
    desc: "Roles decide who can view salaries, approve leave and run payroll. The UI hides what the API refuses.",
  },
  {
    icon: LockKeyhole,
    title: "Every workspace stays separate",
    desc: "Tenant identity comes from the authenticated session, not a client-supplied id.",
  },
  {
    icon: Sparkles,
    title: "The product is the proof",
    desc: "The screenshots on this page come from the actual WorkZenHR interface with sample data.",
  },
] as const

export function ProblemSection({ openDemo }: { openDemo: () => void }) {
  return (
    <section id="problem" aria-labelledby="problem-heading" className="scroll-mt-36 border-t border-stone-200 bg-white py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="problem-heading"
          align="center"
          eyebrow="The problem"
          title="HR breaks when the work lives in five different places"
          description="Manual records, spreadsheet attendance, scattered approvals and month-end payroll cleanup create the same problem every cycle: nobody trusts the numbers."
        />

        <Reveal className="mt-12">
          <div className="bento-card overflow-hidden">
            <div className="grid gap-px bg-stone-200 md:grid-cols-2">
              <div className="bg-rose-50/40 p-6 sm:p-8">
                <p className="text-xs font-semibold uppercase tracking-wider text-rose-700">The old way</p>
                <div className="mt-5 space-y-3">
                  {PROBLEMS.map((item) => (
                    <div key={item.title} className="flex items-start gap-3 rounded-xl border border-rose-100 bg-white/80 p-4">
                      <item.icon className="mt-0.5 h-4 w-4 shrink-0 text-rose-600" aria-hidden="true" />
                      <div>
                        <p className="text-sm font-semibold text-stone-900">{item.title}</p>
                        <p className="mt-1 text-xs leading-relaxed text-stone-600">{item.desc}</p>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
              <div className="bg-emerald-50/40 p-6 sm:p-8">
                <p className="text-xs font-semibold uppercase tracking-wider text-emerald-800">With WorkZen</p>
                <div className="mt-5 space-y-3">
                  {[
                    { title: "One employee record", desc: "Profiles, shifts, documents and leave balances stay connected in real time." },
                    { title: "One attendance ledger", desc: "Punches, shift grace, exceptions and approvals feed the same month-end view." },
                    { title: "Auditable approval trail", desc: "Leave, corrections and balance adjustments carry timestamps and approver notes." },
                    { title: "One-click payroll run", desc: "Versioned statutory rules, LOP and published payslips trace back to source data." },
                  ].map((item) => (
                    <div key={item.title} className="flex items-start gap-3 rounded-xl border border-emerald-100 bg-white/90 p-4">
                      <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                      <div>
                        <p className="text-sm font-semibold text-stone-900">{item.title}</p>
                        <p className="mt-1 text-xs leading-relaxed text-stone-600">{item.desc}</p>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  )
}

export function WorkflowSection({ openDemo }: { openDemo: () => void }) {
  return (
    <section id="workflow" aria-labelledby="workflow-heading" className="scroll-mt-36 border-t border-stone-200 bg-stone-50/60 py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="workflow-heading"
          align="center"
          eyebrow="One connected flow"
          title="From employee record to payslip, without re-entering data"
          description="WorkZen uses one employee, attendance and payroll data model, so each step has a clear source and every change has an audit trail."
        />

        <Reveal className="mt-12">
          <div className="bento-card overflow-hidden p-6 sm:p-8">
            <div className="grid gap-3 md:grid-cols-5">
              {WORKFLOW.map((step, i) => (
                <div key={step.label} className="relative flex flex-col rounded-xl border border-stone-200/90 bg-white p-5 transition-colors hover:border-emerald-300">
                  <div className="flex items-center justify-between">
                    <span className="inline-flex h-6 items-center rounded-full bg-emerald-50 px-2 font-mono text-[11px] font-semibold text-emerald-800">0{i + 1}</span>
                    <step.icon className="h-4 w-4 text-emerald-800" aria-hidden="true" />
                  </div>
                  <h3 className="mt-4 text-sm font-semibold text-stone-900">{step.label}</h3>
                  <p className="mt-1 text-xs leading-relaxed text-stone-600">{step.desc}</p>
                </div>
              ))}
            </div>
            <div className="mt-6 flex flex-col items-start justify-between gap-4 border-t border-stone-100 pt-6 sm:flex-row sm:items-center">
              <p className="text-sm text-stone-600">
                <span className="mr-2 inline-flex items-center gap-1.5 rounded-full bg-[#f8e9be] px-2 py-0.5 text-[11px] font-semibold text-[#7a5b12]">
                  <span className="h-1.5 w-1.5 rounded-full bg-[#b45309]" />
                  Exceptions stay visible
                </span>
                Attendance exceptions, leave balances and statutory rules feed the same payroll run.
              </p>
              <Button variant="outline" className="rounded-full border-stone-300 bg-white" onClick={openDemo}>
                Walk through the flow
              </Button>
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  )
}

const PLATFORM_VIEWS = [
  {
    role: "HR & Payroll Admin",
    desc: "Run the month from one dashboard: employees, attendance, leave approvals, statutory rules and payroll.",
    src: "/screens/audit-payrolladmin-dash.png",
    alt: "WorkZenHR admin dashboard with employee, attendance, leave and payroll modules",
  },
  {
    role: "Manager",
    desc: "Review team exceptions and approvals with manager-scoped views and a clear audit trail.",
    src: "/screens/audit-approve-flow.png",
    alt: "WorkZenHR payroll approval workflow with runs, rules and statutory versions",
  },
  {
    role: "Employee",
    desc: "Check attendance, apply for leave, view balances and open published payslips from self-service.",
    src: "/screens/audit-ess-dash.png",
    alt: "WorkZenHR employee self-service dashboard with attendance, leave and payslips",
  },
] as const

export function PlatformOverviewSection() {
  return (
    <section id="platform" aria-labelledby="platform-heading" className="scroll-mt-36 border-t border-stone-200 bg-white py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="platform-heading"
          align="center"
          eyebrow="Platform overview"
          title="One product, shaped around each role"
          description="The same connected workspace serves the people running HR, the managers approving work and the employees checking their own information."
        />
        <div className="mt-12 grid gap-6 lg:grid-cols-3">
          {PLATFORM_VIEWS.map((view, i) => (
            <Reveal key={view.role} delayMs={i * 60}>
              <div className="bento-card h-full overflow-hidden">
                <div className="border-b border-stone-100 bg-stone-50/80 px-5 py-3">
                  <p className="text-sm font-semibold text-stone-900">{view.role}</p>
                  <p className="mt-1 text-xs leading-relaxed text-stone-600">{view.desc}</p>
                </div>
                <img src={view.src} alt={view.alt} width={1440} height={900} loading="lazy" className="block max-h-[300px] w-full object-contain object-top" />
              </div>
            </Reveal>
          ))}
        </div>
        <p className="mt-4 text-xs text-stone-500">Illustrative product screenshots with sample data.</p>
      </div>
    </section>
  )
}

export function ReportsSection() {
  return (
    <section id="reports" aria-labelledby="reports-heading" className="scroll-mt-36 border-t border-stone-200 bg-white py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal className="grid items-center gap-10 lg:grid-cols-12">
          <div className="lg:col-span-5">
            <SectionHeading
              id="reports-heading"
              eyebrow="Reports & analytics"
              title="Answers for HR, finance and founders"
              description="Review headcount, attendance and payroll data in the workspace, then export reports and statutory worksheets as CSV when finance needs them."
            />
            <ul className="mt-6 space-y-3 text-sm text-stone-700">
              {[
                "Headcount, attendance and payroll reports from live workspace data",
                "Employee directory, attendance and report exports",
                "Payroll worksheets with clear preview labeling",
                "Audit logs for changes and decisions",
              ].map((item) => (
                <li key={item} className="flex items-start gap-2.5">
                  <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                  <span>{item}</span>
                </li>
              ))}
            </ul>
          </div>
          <div className="lg:col-span-7">
            <div className="glass-panel overflow-hidden p-2 sm:p-3">
              <div className="overflow-hidden rounded-2xl border border-white/80 bg-white shadow-[0_24px_60px_-24px_rgba(6,78,59,0.22)]">
                <div className="flex items-center gap-3 border-b border-stone-100 bg-stone-50/80 px-4 py-2.5">
                  <div className="flex items-center gap-1.5" aria-hidden="true">
                    <span className="h-2.5 w-2.5 rounded-full bg-rose-400" />
                    <span className="h-2.5 w-2.5 rounded-full bg-amber-400" />
                    <span className="h-2.5 w-2.5 rounded-full bg-emerald-500" />
                  </div>
                  <span className="mx-auto font-mono text-[11px] text-stone-500">acme.workzenhr.in/payroll/runs</span>
                </div>
                <img
                  src="/screens/audit-run-detail.png"
                  alt="WorkZenHR payroll run list with period, status, employee count, gross pay, deductions and net payout"
                  width={1280}
                  height={720}
                  loading="lazy"
                  className="block max-h-[520px] w-full object-contain object-top"
                />
              </div>
            </div>
            <p className="mt-3 text-xs text-stone-500">Illustrative product screenshot with sample data.</p>
          </div>
        </Reveal>
      </div>
    </section>
  )
}

export function ProofSection({ openDemo }: { openDemo: () => void }) {
  return (
    <section id="why" aria-labelledby="why-heading" className="scroll-mt-36 border-t border-stone-200 bg-stone-50/40 py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="why-heading"
          align="center"
          eyebrow="Why WorkZen"
          title="A serious system for the parts of HR that must be right"
          description="No invented customer logos or performance claims. The case for WorkZen is the product itself: connected records, enforced permissions and an auditable payroll trail."
        />

        <div className="mt-12 grid gap-4 md:grid-cols-3">
          {PROOF_POINTS.map((item, i) => (
            <Reveal key={item.title} delayMs={i * 60}>
              <div className="bento-card h-full p-6">
                <item.icon className="h-5 w-5 text-emerald-800" aria-hidden="true" />
                <h3 className="mt-4 text-base font-semibold tracking-tight text-stone-900">{item.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-stone-600">{item.desc}</p>
              </div>
            </Reveal>
          ))}
        </div>

        <Reveal className="mt-10">
          <div className="glass-panel flex flex-col items-start justify-between gap-5 p-6 sm:flex-row sm:items-center sm:p-8">
            <div className="flex items-start gap-3">
              <ScanEye className="mt-0.5 h-5 w-5 shrink-0 text-emerald-800" aria-hidden="true" />
              <div>
                <h3 className="text-base font-semibold text-stone-900">See the real workspace, not a mockup</h3>
                <p className="mt-1 text-sm text-stone-600">Book a focused walkthrough using the modules your team actually needs.</p>
              </div>
            </div>
            <Button className="marketing-cta marketing-primary shrink-0 rounded-full px-6" onClick={openDemo}>
              Book a demo <ArrowRight className="ml-2 h-4 w-4" />
            </Button>
          </div>
        </Reveal>
      </div>
    </section>
  )
}
