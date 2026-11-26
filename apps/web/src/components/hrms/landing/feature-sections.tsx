"use client"

import { useRef, useState } from "react"
import { Check, Lock, ShieldCheck, Users, UserCheck, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"
import { SectionHeading } from "./section-heading"
import { LARGE_FEATURES, MEDIUM_FEATURES } from "./data-features"

type Category = "all" | "payroll" | "time" | "people"

const CATEGORIES: { id: Category; label: string }[] = [
  { id: "all", label: "All modules" },
  { id: "payroll", label: "Payroll & Compliance" },
  { id: "time", label: "Time & Attendance" },
  { id: "people", label: "People & Talent" },
]

const MODULE_CATEGORY: Record<string, Exclude<Category, "all">> = {
  "Payroll engine": "payroll",
  "Statutory compliance": "payroll",
  "Attendance & check-ins": "time",
  "Leave management": "time",
  "Employee self-service": "time",
  "Recruitment ATS": "people",
  "Performance & goals": "people",
  "Records & documents": "people",
}

const SHOWCASE_TABS = [
  {
    id: "payroll-run",
    label: "Payroll Run",
    url: "acme.workzenhr.in/payroll",
    caption: "Draft, approve and pay workflow with line-by-line gross, deductions and net pay.",
    src: "/screens/audit-run-detail.png",
    alt: "Payroll run detail with employee-wise gross, deductions and net pay",
    mobile: false,
  },
  {
    id: "statutory-rules",
    label: "Statutory Rules",
    url: "acme.workzenhr.in/payroll/rules",
    caption: "Versioned EPF, ESIC, Professional Tax, TDS and Gratuity rules.",
    src: "/screens/audit-payroll-rules.png",
    alt: "Versioned statutory payroll rules configuration",
    mobile: false,
  },
  {
    id: "ess-dashboard",
    label: "Employee Self-Service",
    url: "acme.workzenhr.in/workspace",
    caption: "Employees check attendance, apply for leave and view company updates.",
    src: "/screens/audit-ess-dash.png",
    alt: "Employee self-service dashboard with leave and attendance",
    mobile: false,
  },
  {
    id: "payslip-detail",
    label: "Payslip & Audit",
    url: "acme.workzenhr.in/payslips",
    caption: "Every payslip traces back to the exact statutory rule version and attendance snapshot.",
    src: "/screens/audit-payslip-statutory.png",
    alt: "Payslip with statutory computation detail",
    mobile: false,
  },
  {
    id: "mobile-ess",
    label: "Mobile App",
    url: "WorkZenHR ESS · iOS & Android",
    caption: "GPS punches and leave requests directly on the employee's phone.",
    src: "/screens/audit-ess-dash-mobile.png",
    alt: "WorkZenHR mobile employee self-service dashboard",
    mobile: true,
  },
] as const

export function FullFeaturesSection({
  navigate,
  openDemo,
}: {
  navigate?: (to: string) => void
  openDemo: () => void
}) {
  const [activeTab, setActiveTab] = useState<(typeof SHOWCASE_TABS)[number]["id"]>("payroll-run")
  const [category, setCategory] = useState<Category>("all")
  const tabRefs = useRef<Record<string, HTMLButtonElement | null>>({})

  const allModules = [...LARGE_FEATURES, ...MEDIUM_FEATURES]
  const visibleModules =
    category === "all"
      ? allModules
      : allModules.filter((m) => MODULE_CATEGORY[m.title] === category)

  const currentTab = SHOWCASE_TABS.find((t) => t.id === activeTab) ?? SHOWCASE_TABS[0]

  return (
    <section id="features" aria-labelledby="features-heading" className="scroll-mt-20 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        {/* Centered Header + Dual CTA */}
        <div className="mx-auto max-w-3xl text-center">
          <SectionHeading
            id="features-heading"
            align="center"
            title="Core HR to payroll, in one system"
            description="Employee records, attendance, leave, payroll, recruitment and performance share one data model and one permission system."
          />
          <div className="mt-7 flex flex-col items-center justify-center gap-3 sm:flex-row">
            {navigate && (
              <Button
                type="button"
                size="lg"
                onClick={() => navigate("/signup?plan=STARTER")}
                className="h-11 bg-emerald-800 px-6 text-[15px] font-medium text-white hover:bg-emerald-900"
              >
                Create free workspace
              </Button>
            )}
            <Button
              type="button"
              size="lg"
              variant="outline"
              onClick={openDemo}
              className="h-11 border-stone-300 bg-white px-6 text-[15px] text-stone-700 hover:bg-stone-50"
            >
              <Video className="mr-2 h-4 w-4 text-emerald-800" />
              Request a demo
            </Button>
          </div>
        </div>

        {/* Interactive Product Walkthrough */}
        <div className="relative mt-12">

          <div className="relative rounded-2xl border border-stone-200 bg-white p-4 shadow-[0_24px_60px_-24px_rgba(6,78,59,0.2)] sm:p-6">
            <div className="flex flex-col gap-3 border-b border-stone-100 pb-4 sm:flex-row sm:items-center sm:justify-between">
              <div
                role="tablist"
                aria-label="Product screens"
                aria-orientation="horizontal"
                onKeyDown={(e) => {
                  const idx = SHOWCASE_TABS.findIndex((t) => t.id === activeTab)
                  const nextId =
                    e.key === "ArrowRight"
                      ? SHOWCASE_TABS[(idx + 1) % SHOWCASE_TABS.length].id
                      : e.key === "ArrowLeft"
                        ? SHOWCASE_TABS[(idx - 1 + SHOWCASE_TABS.length) % SHOWCASE_TABS.length].id
                        : e.key === "Home"
                          ? SHOWCASE_TABS[0].id
                          : e.key === "End"
                            ? SHOWCASE_TABS[SHOWCASE_TABS.length - 1].id
                            : null
                  if (nextId) {
                    e.preventDefault()
                    setActiveTab(nextId)
                    tabRefs.current[nextId]?.focus()
                  }
                }}
                className="flex flex-wrap gap-1.5"
              >
                {SHOWCASE_TABS.map((tab) => {
                  const selected = tab.id === activeTab
                  return (
                    <button
                      key={tab.id}
                      id={`tab-${tab.id}`}
                      ref={(el) => { tabRefs.current[tab.id] = el }}
                      role="tab"
                      type="button"
                      aria-selected={selected}
                      aria-controls={`panel-${tab.id}`}
                      tabIndex={selected ? 0 : -1}
                      onClick={() => setActiveTab(tab.id)}
                      className={cn(
                        "rounded-md px-3.5 py-1.5 text-xs font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
                        selected
                          ? "bg-emerald-800 text-white"
                          : "bg-stone-100 text-stone-700 hover:bg-stone-200/70 hover:text-stone-900"
                      )}
                    >
                      {tab.label}
                    </button>
                  )
                })}
              </div>
              <p className="text-xs text-stone-600">{currentTab.caption}</p>
            </div>

            {SHOWCASE_TABS.map((tab) => (
              <div
                key={tab.id}
                role="tabpanel"
                id={`panel-${tab.id}`}
                aria-labelledby={`tab-${tab.id}`}
                hidden={tab.id !== activeTab}
              >
                {tab.mobile ? (
                  <div className="mt-5 flex justify-center rounded-xl bg-stone-50/80 py-8">
                    <div className="w-full max-w-[300px] overflow-hidden rounded-[2rem] border-4 border-emerald-900 bg-white shadow-xl shadow-emerald-950/15">
                      <div className="flex items-center justify-between border-b border-stone-100 bg-stone-50 px-5 py-2.5 text-[11px] font-medium text-stone-600">
                        <span>{tab.url}</span>
                        <span className="text-emerald-800">Sample screenshot</span>
                      </div>
                      <img
                        src={tab.src}
                        alt={tab.alt}
                        width={300}
                        height={600}
                        loading="lazy"
                        className="block w-full"
                      />
                    </div>
                  </div>
                ) : (
                  <div className="mt-5 overflow-hidden rounded-xl border border-stone-200 bg-white">
                    <div className="flex items-center gap-3 border-b border-stone-100 bg-stone-50/80 px-4 py-2">
                      <div className="flex items-center gap-1.5">
                        <span className="h-2.5 w-2.5 rounded-full bg-rose-400" />
                        <span className="h-2.5 w-2.5 rounded-full bg-amber-400" />
                        <span className="h-2.5 w-2.5 rounded-full bg-emerald-500" />
                      </div>
                      <div className="mx-auto flex items-center gap-1.5 rounded border border-stone-200 bg-white px-3 py-0.5">
                        <Lock className="h-3 w-3 text-emerald-800" />
                        <span className="font-mono text-[11px] text-stone-500">{tab.url}</span>
                      </div>
                      <div className="hidden w-10 sm:block" aria-hidden="true" />
                    </div>
                    <img
                      src={tab.src}
                      alt={tab.alt}
                      width={1280}
                      height={720}
                      loading="lazy"
                      className="block max-h-[520px] w-full object-contain object-top"
                    />
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>

        {/* Category Filter + Balanced 2-Column Module Index */}
        <div className="mt-16">
          <div className="flex flex-col gap-4 border-b border-stone-200 pb-5 sm:flex-row sm:items-end sm:justify-between">
            <div>
              <h2 className="text-xl font-semibold tracking-tight text-stone-900 sm:text-2xl">
                Every module, connected
              </h2>
              <p className="mt-1 text-sm text-stone-600">
                Start with core HR and attendance for free, and turn on payroll or talent modules as you grow.
              </p>
            </div>
            <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter modules by category">
              {CATEGORIES.map((cat) => (
                <button
                  key={cat.id}
                  type="button"
                  aria-pressed={category === cat.id}
                  onClick={() => setCategory(cat.id)}
                  className={cn(
                    "rounded-md px-3 py-1.5 text-xs font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
                    category === cat.id
                      ? "bg-emerald-800 text-white"
                      : "bg-stone-100 text-stone-700 hover:bg-stone-200/80"
                  )}
                >
                  {cat.label}
                </button>
              ))}
            </div>
          </div>

          <div className="mt-8 grid gap-x-12 gap-y-10 md:grid-cols-2">
            {visibleModules.map((feat) => (
              <div key={feat.title} className="border-t border-stone-200 pt-6">
                <div className="flex items-center gap-3">
                  <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-emerald-50 text-emerald-800 ring-1 ring-emerald-700/15">
                    <feat.icon className="h-4 w-4" />
                  </span>
                  <h3 className="text-base font-semibold tracking-tight text-stone-900">{feat.title}</h3>
                </div>
                <p className="mt-3 text-sm leading-relaxed text-stone-600">{feat.desc}</p>
                <ul className="mt-4 grid gap-1.5 sm:grid-cols-1">
                  {feat.bullets.map((b) => (
                    <li key={b} className="flex items-start gap-2 text-xs text-stone-700">
                      <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-800" aria-hidden="true" />
                      <span>{b}</span>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </div>

        {/* Role-based Access Band */}
        <div className="mt-16 border-t border-stone-200 pt-12">
          <div className="max-w-2xl">
            <h2 className="text-xl font-semibold tracking-tight text-stone-900 sm:text-2xl">
              One workspace, tailored to every role
            </h2>
            <p className="mt-1.5 text-sm text-stone-600">
              Permissions are enforced server-side on every request so salary data and statutory rules stay strictly scoped.
            </p>
          </div>
          <div className="mt-8 grid gap-8 sm:grid-cols-3">
            {[
              {
                icon: ShieldCheck,
                role: "HR & Payroll Admins",
                desc: "Run payroll, configure EPF/ESI/PT/TDS rules, manage org structure, and export audit-ready reports.",
              },
              {
                icon: UserCheck,
                role: "Reporting Managers",
                desc: "Approve team leave and attendance exceptions, track team goals, and review candidates without seeing org-wide salaries.",
              },
              {
                icon: Users,
                role: "Employees (Web & Mobile)",
                desc: "GPS check-in/out, apply for leave, download itemised payslips, and view holiday calendars from one app.",
              },
            ].map((item) => (
              <div key={item.role} className="border-t border-stone-200 pt-5">
                <item.icon className="h-5 w-5 text-emerald-800" />
                <h3 className="mt-3 text-sm font-semibold text-stone-900">{item.role}</h3>
                <p className="mt-1.5 text-xs leading-relaxed text-stone-600">{item.desc}</p>
              </div>
            ))}
          </div>
        </div>

        {/* Bottom CTA */}
        {navigate && (
          <div className="mt-14 flex flex-col items-start justify-between gap-4 rounded-2xl bg-[#101B16] px-6 py-8 text-white sm:flex-row sm:items-center sm:px-10">
            <div>
              <h2 className="text-lg font-semibold text-white">Ready to test it with your team?</h2>
              <p className="mt-1 text-sm text-emerald-50/90">
                Free forever for up to 10 employees. No credit card required.
              </p>
            </div>
            <div className="flex shrink-0 items-center gap-3">
              <Button
                type="button"
                variant="outline"
                onClick={() => navigate("/pricing")}
                className="border-white/30 bg-transparent text-white hover:bg-white/10 hover:text-white"
              >
                View pricing
              </Button>
              <Button
                type="button"
                onClick={() => navigate("/signup?plan=STARTER")}
                className="bg-white font-semibold text-emerald-900 hover:bg-emerald-50"
              >
                Create free workspace
              </Button>
            </div>
          </div>
        )}
      </div>
    </section>
  )
}
