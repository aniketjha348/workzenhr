"use client"
// Marketing landing page — mirrored section-for-section from the reference
// design, with every class verified against the reference DOM: centered hero
// (emerald-700 headline tail, bordered stone-50 badge, max-w-2xl copy) over a
// skeleton browser-mock; white bordered shadow-sm icon tiles; 2-col product
// split; dashed stone-200 step connectors; emerald-600/80 chart bars;
// highlighted pricing card with an overlapping badge; narrow centered FAQ;
// stone-900 CTA band. System font stack on this surface only; the rest of the
// app keeps Geist.
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from "@/components/ui/accordion"
import { Button } from "@/components/ui/button"
import {
  Users, CalendarCheck, PlaneTakeoff, Wallet, UserSearch, Target, Smartphone, BarChart3,
  ArrowUp, ArrowRight, Check, ShieldCheck, Zap, Globe, Clock, FileText, Bell, LockKeyhole,
  Menu, X, Cpu, Factory, Briefcase, Store,
} from "lucide-react"
import { useEffect, useState } from "react"
import { cn } from "@/lib/utils"
import type { Session } from "@/components/hrms/app-root"
import { WorkZenLogo } from "@/components/hrms/logo"
import { Reveal } from "@/components/hrms/primitives"
import { FAQS } from "@/lib/marketing-content"
import { ADMIN_HOST, WWW_HOST, hostUrl, tenantHost } from "@/lib/host"

// Section label above headings — sentence case, emerald, semibold (14px).
function SectionLabel({ children, center }: { children: React.ReactNode; center?: boolean }) {
  return <p className={cn("text-sm font-semibold text-emerald-700", center && "text-center")}>{children}</p>
}

const NAV_SECTIONS = [
  { id: "features", label: "Features" },
  { id: "product", label: "Product" },
  { id: "how", label: "How it works" },
  { id: "solutions", label: "Solutions" },
  { id: "pricing", label: "Pricing" },
  { id: "faq", label: "FAQ" },
]

const FEATURES = [
  { icon: Users, title: "Employee management", desc: "Single source of truth for every profile — org structure, documents, emergency contacts and history." },
  { icon: CalendarCheck, title: "Attendance", desc: "Daily attendance, self check-in with late/overtime tracking, corrections and shift-ready architecture." },
  { icon: PlaneTakeoff, title: "Leave management", desc: "Configurable leave types, balances, approval workflows and a team-wide holiday calendar." },
  { icon: Wallet, title: "Payroll (India-ready)", desc: "Versioned statutory rules for EPF, ESIC, PT and TDS — computed, approved and published as payslips." },
  { icon: UserSearch, title: "Recruitment ATS", desc: "Job openings, candidate pipelines, interview scheduling and structured feedback." },
  { icon: Target, title: "Performance", desc: "Review cycles, self and manager ratings, goals with progress tracking." },
  { icon: Smartphone, title: "Employee self-service", desc: "Personal dashboard for attendance, leave, payslips, announcements and documents." },
  { icon: BarChart3, title: "Reports & analytics", desc: "Headcount, attendance, leave, attrition and payroll reports — exportable to CSV." },
]

const PRODUCT_POINTS = [
  "Workspace-per-organization with server-side tenant resolution",
  "Role-based access across 8 default roles and every module",
  "Attendance engine extensible to biometric and GPS sources",
  "Payslips published straight to employee self-service",
  "Audit logs for platform and workspace actions",
]

const BENEFITS = [
  { icon: LockKeyhole, title: "Isolated by design", desc: "Every workspace is provisioned on its own subdomain with server-side tenant resolution. Data is scoped at the database layer — never by client filtering." },
  { icon: Zap, title: "Operational from day one", desc: "New workspaces arrive pre-configured: leave types, statutory payroll rules, shifts and holiday calendars." },
  { icon: ShieldCheck, title: "Permissions that mean it", desc: "Eight default roles with granular module permissions. Payroll is invisible to everyone without explicit rights — including managers." },
  { icon: Globe, title: "India-ready compliance", desc: "Payroll rules are versioned configuration, not code. Update EPF or PT slabs the day the notification arrives — no release required." },
]

const SOLUTIONS = [
  { icon: Cpu, title: "Technology & SaaS", desc: "Fast-moving teams with distributed locations, contractors and probation tracking." },
  { icon: Factory, title: "Manufacturing", desc: "Shifts, attendance discipline and overtime rules with audit trails for corrections." },
  { icon: Briefcase, title: "Professional services", desc: "Utilization-focused org charts, delegated approvals and client-ready reporting." },
  { icon: Store, title: "Retail & multi-branch", desc: "Branch-level directories, holiday calendars per state, consolidated headcount reporting." },
]

const STEPS = [
  { title: "Create your workspace", desc: "Sign up, pick your subdomain and plan. Provisioning runs in a single transaction — leave types, statutory payroll rules, shifts and settings arrive pre-configured." },
  { title: "Invite your team", desc: "Add employees and grant one of eight roles — from owner to employee self-service. Invited users receive a temporary password they change at first login." },
  { title: "Run HR on autopilot", desc: "Mark attendance, approve leave, compute payroll from versioned EPF/ESI/PT/TDS rules and publish payslips straight to employee self-service." },
]

const INTEGRATIONS = [
  { name: "Razorpay", desc: "Subscription billing abstraction with Indian payment rails", tag: "Configurable" },
  { name: "SMTP email", desc: "Transactional email for invites, approvals and payslip alerts", tag: "Configurable" },
  { name: "S3-compatible storage", desc: "Signed-URL document storage abstraction", tag: "Pluggable" },
  { name: "Biometric devices", desc: "Attendance source-of-truth adapters (planned architecture)", tag: "Roadmap" },
  { name: "GPS check-in", desc: "Field-attendance extension point in the attendance engine", tag: "Roadmap" },
  { name: "REST API", desc: "Versioned /api/v1 endpoints with scoped access", tag: "Available" },
]

const PLANS = [
  {
    code: "STARTER", name: "Starter", price: 0, max: "Up to 10 employees",
    desc: "Get your team organized with core HR, attendance and leave.",
    features: ["Core HR & employee records", "Attendance & leave management", "Employee self-service", "Holidays & announcements", "Community support"],
    cta: "Start free",
  },
  {
    code: "PROFESSIONAL", name: "Professional", price: 99, max: "Unlimited employees",
    desc: "Everything in Starter plus payroll, shifts and standard reporting.",
    features: ["Everything in Starter", "Payroll engine & payslips", "Versioned EPF / ESIC / PT / TDS rules", "LOP proration & employer cost tracking", "Shifts & overtime", "Standard reports & CSV export", "Email support"],
    cta: "Start 14-day trial", popular: true,
  },
  {
    code: "BUSINESS", name: "Business", price: 179, max: "Unlimited employees",
    desc: "Advanced HR operations: recruitment, performance and documents.",
    features: ["Everything in Professional", "Recruitment & applicant tracking", "Performance reviews & goals", "Document vault with access control", "Advanced analytics", "Priority support"],
    cta: "Start 14-day trial",
  },
  {
    code: "ENTERPRISE", name: "Enterprise", price: 299, max: "Unlimited employees",
    desc: "For large organizations with advanced security and control needs.",
    features: ["Everything in Business", "SSO & SCIM provisioning", "Custom domain mapping", "Audit exports & DPA", "Dedicated success manager", "99.9% uptime SLA"],
    cta: "Talk to us",
  },
]

// ---------- hero dashboard mock (skeleton UI, no images) ----------
// Labels are intentionally placeholder bars — numbers, nav and the URL pill
// carry the story: a wireframe of the workspace rather than committed content.
function DashboardMock() {
  const stats = [
    { v: "15", tone: "text-stone-900" },
    { v: "11", tone: "text-emerald-700" },
    { v: "2", tone: "text-stone-900" },
    { v: "3", tone: "text-stone-900" },
  ]
  const bars = [42, 58, 45, 70, 62, 78, 55, 82, 68, 74, 60, 88, 72, 64]
  const avatars = ["bg-emerald-700/10", "bg-teal-700/10", "bg-stone-600/10"]
  return (
    <div aria-hidden="true" className="overflow-hidden rounded-xl border border-stone-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04),0_16px_48px_-24px_rgba(0,0,0,0.16)]">
      <div className="flex items-center gap-1.5 border-b border-stone-100 bg-stone-50/60 px-4 py-2.5">
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="ml-3 hidden rounded-md border border-stone-200 bg-white px-2.5 py-1 text-[11px] text-stone-400 sm:block">acme.workzenhr.in</span>
      </div>
      <div className="grid grid-cols-1 md:grid-cols-[180px_1fr]">
        <div className="hidden border-r border-stone-100 p-3 md:block">
          <div className="mb-3 flex items-center gap-2 px-2">
            <span className="h-6 w-6 rounded-md bg-emerald-700" />
            <span className="h-2.5 w-20 rounded bg-stone-200" />
          </div>
          {["Dashboard", "Employees", "Attendance", "Leave", "Payroll", "Recruitment", "Reports"].map((item, i) => (
            <div key={item} className={cn("mb-1 flex items-center gap-2.5 rounded-md px-2.5 py-1.5 text-[12px]", i === 0 ? "bg-emerald-50 font-medium text-emerald-800" : "text-stone-500")}>
              <span className={cn("h-1.5 w-1.5 rounded-full", i === 0 ? "bg-emerald-600" : "bg-stone-300")} />
              {item}
            </div>
          ))}
        </div>
        <div className="p-5">
          <div className="flex items-center justify-between">
            <div>
              <div className="h-3 w-28 rounded bg-stone-300" />
              <div className="mt-1.5 h-2 w-40 rounded bg-stone-100" />
            </div>
            <div className="h-7 w-20 shrink-0 rounded-md bg-emerald-600" />
          </div>
          <div className="mt-5 grid grid-cols-2 gap-3 lg:grid-cols-4">
            {stats.map((s) => (
              <div key={s.v} className="rounded-lg border border-stone-100 p-3">
                <div className="h-1.5 w-16 rounded bg-stone-200" />
                <p className={cn("mt-2 text-xl font-semibold tabular-nums", s.tone)}>{s.v}</p>
              </div>
            ))}
          </div>
          <div className="mt-4 grid gap-3 lg:grid-cols-5">
            <div className="rounded-lg border border-stone-100 p-3 lg:col-span-3">
              <div className="mb-3 flex items-center justify-between">
                <div className="h-2 w-24 rounded bg-stone-300" />
                <div className="h-5 w-14 rounded bg-stone-100" />
              </div>
              <div className="flex h-24 items-end gap-1.5">
                {bars.map((h, i) => (
                  <div key={i} className="flex-1 rounded-sm bg-emerald-600/80" style={{ height: `${h}%` }} />
                ))}
              </div>
            </div>
            <div className="space-y-2 rounded-lg border border-stone-100 p-3 lg:col-span-2">
              <div className="h-2 w-20 rounded bg-stone-300" />
              {avatars.map((av, i) => (
                <div key={i} className="flex items-center gap-2.5 rounded-md border border-stone-50 p-2">
                  <span className={cn("h-7 w-7 shrink-0 rounded-full", av)} />
                  <div className="flex-1">
                    <div className="h-1.5 w-20 rounded bg-stone-300" />
                    <div className="mt-1 h-1.5 w-14 rounded bg-stone-100" />
                  </div>
                  <span className="h-4 w-12 shrink-0 rounded-full bg-stone-200" />
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}

export default function LandingPage({ navigate, session }: { navigate: (to: string) => void; session: Session | null }) {
  const [menuOpen, setMenuOpen] = useState(false)
  const [scrolled, setScrolled] = useState(false)
  // Honor prefers-reduced-motion for programmatic scrolling; entrance reveals are
  // handled by the CSS-only Reveal primitive (which checks the setting internally).
  const prefersReducedMotion = () =>
    typeof window !== "undefined" && !!window.matchMedia?.("(prefers-reduced-motion: reduce)").matches

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8)
    onScroll()
    window.addEventListener("scroll", onScroll, { passive: true })
    return () => window.removeEventListener("scroll", onScroll)
  }, [])

  const go = (id: string) => {
    setMenuOpen(false)
    document.getElementById(id)?.scrollIntoView({ behavior: prefersReducedMotion() ? "auto" : "smooth" })
  }

  return (
    <div
      className="flex min-h-screen flex-col bg-white text-stone-900"
      style={{ fontFamily: "ui-sans-serif, system-ui, sans-serif" }}
    >
      <a
        href="#main"
        className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-[60] focus:rounded-md focus:border focus:border-stone-300 focus:bg-white focus:px-4 focus:py-2.5 focus:text-sm focus:font-medium focus:text-stone-900 focus:shadow-md"
      >
        Skip to content
      </a>
      {/* navbar */}
      <header className={cn("sticky top-0 z-40 border-b transition-colors duration-200", scrolled ? "border-stone-200 bg-white" : "border-transparent bg-white")}>
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <WorkZenLogo onClick={() => navigate("/")} />
          <nav aria-label="Main" className="hidden items-center gap-1 md:flex">
            {NAV_SECTIONS.map((s) => (
              <button
                type="button"
                key={s.id}
                onClick={() => go(s.id)}
                className="rounded-md px-3 py-2 text-sm text-stone-600 transition-colors hover:bg-stone-100 hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
              >
                {s.label}
              </button>
            ))}
          </nav>
          <div className="hidden items-center gap-2 md:flex">
            {session?.authenticated ? (
              <Button size="sm" onClick={() => navigate(session.surface === "platform" ? hostUrl(ADMIN_HOST) : hostUrl(tenantHost(session.tenant?.slug || "")))} className="bg-emerald-700 hover:bg-emerald-800">
                Open workspace
              </Button>
            ) : (
              <>
                <Button variant="ghost" size="sm" onClick={() => navigate(hostUrl(WWW_HOST, "/login"))} className="text-stone-700 hover:text-stone-900">Log in</Button>
                <Button size="sm" onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="bg-emerald-700 hover:bg-emerald-800">Start free trial</Button>
              </>
            )}
          </div>
          <button type="button" className="rounded-md p-2 text-stone-700 transition-colors hover:bg-stone-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600 md:hidden" onClick={() => setMenuOpen((v) => !v)} aria-label={menuOpen ? "Close menu" : "Open menu"} aria-expanded={menuOpen}>
            {menuOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
          </button>
        </div>
        {menuOpen && (
          <div className="border-t border-stone-200 bg-white px-4 py-3 md:hidden">
            {NAV_SECTIONS.map((s) => (
              <button type="button" key={s.id} onClick={() => go(s.id)} className="block w-full rounded-md px-3 py-3 text-left text-sm text-stone-700 transition-colors hover:bg-stone-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">{s.label}</button>
            ))}
            <div className="mt-2 flex gap-2 border-t border-stone-100 pt-3">
              {session?.authenticated ? (
                <Button size="sm" className="h-11 flex-1 bg-emerald-700 hover:bg-emerald-800" onClick={() => { setMenuOpen(false); navigate(session.surface === "platform" ? hostUrl(ADMIN_HOST) : hostUrl(tenantHost(session.tenant?.slug || ""))) }}>
                  Open workspace
                </Button>
              ) : (
                <>
                  <Button variant="outline" size="sm" className="h-11 flex-1" onClick={() => { setMenuOpen(false); navigate(hostUrl(WWW_HOST, "/login")) }}>Log in</Button>
                  <Button size="sm" className="h-11 flex-1 bg-emerald-700 hover:bg-emerald-800" onClick={() => { setMenuOpen(false); navigate(hostUrl(WWW_HOST, "/signup")) }}>Start free trial</Button>
                </>
              )}
            </div>
          </div>
        )}
      </header>

      <main id="main" tabIndex={-1} className="focus:outline-none">
        {/* hero */}
        <section id="top" aria-labelledby="hero-heading" className="relative">
          <div className="mx-auto max-w-6xl px-4 pb-16 pt-20 sm:px-6 sm:pt-28">
            <Reveal className="mx-auto max-w-3xl text-center">
              <span className="inline-flex items-center gap-2 rounded-full border border-stone-200 bg-stone-50 px-3 py-1 text-xs font-medium text-stone-600">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" aria-hidden="true" />
                Multi-tenant HRMS · organization-isolated workspaces
              </span>
              <h1 id="hero-heading" className="mt-6 text-balance text-4xl font-semibold leading-[1.1] tracking-tight text-stone-900 sm:text-6xl">
                HR operations that run themselves — <span className="text-emerald-700">down to the payslip</span>
              </h1>
              <p className="mx-auto mt-5 max-w-2xl text-pretty text-base leading-relaxed text-stone-600 sm:text-lg">
                WorkZenHR gives every organization its own secure workspace for employees, attendance, leave, Indian payroll, recruitment and performance — with self-service your team actually enjoys using.
              </p>
              <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
                <Button size="lg" onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="h-11 rounded-lg bg-emerald-700 px-4 text-[15px] font-medium shadow-[0_1px_2px_rgba(0,0,0,0.12)] hover:bg-emerald-800">
                  Get started free <ArrowRight className="ml-2 h-4 w-4" aria-hidden="true" />
                </Button>
                <Button size="lg" variant="outline" onClick={() => go("product")} className="h-11 rounded-lg border-stone-300 px-4 text-[15px] text-stone-700 hover:bg-stone-50">
                  See the product
                </Button>
              </div>
              <p className="mt-4 text-xs text-stone-500">Free Starter plan · No credit card · Provisioned in under a minute</p>
            </Reveal>
            <Reveal delayMs={80} className="mx-auto mt-14 w-full max-w-5xl">
              <DashboardMock />
            </Reveal>
          </div>
        </section>

        {/* trusted by */}
        <section className="border-y border-stone-100 bg-stone-50/60" aria-label="Workspaces running on WorkZenHR">
          <Reveal className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
            <p className="text-center text-xs font-medium uppercase tracking-wider text-stone-500">Workspaces running on WorkZenHR</p>
            <div className="mt-5 flex flex-wrap items-center justify-center gap-x-10 gap-y-4">
              <span className="text-[15px] font-semibold tracking-tight text-stone-500">Acme Industries</span>
              <span className="text-[15px] font-semibold tracking-tight text-stone-500">Technova Labs</span>
              <span className="text-[15px] font-semibold tracking-tight text-stone-500">Northwind Trading</span>
              <span className="text-[13px] font-medium text-stone-500">+ your organization</span>
            </div>
            <p className="mt-3 text-center text-[11px] text-stone-500">Demo workspaces included in this deployment — sign up to add yours.</p>
          </Reveal>
        </section>

        {/* features */}
        <section id="features" aria-labelledby="features-heading" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-20 sm:px-6">
          <Reveal>
            <div className="max-w-2xl">
              <SectionLabel>Features</SectionLabel>
              <h2 id="features-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Every module your HR team runs on, one system</h2>
              <p className="mt-3 text-stone-600">From the first offer letter to every month-end payroll — with permissions that keep sensitive data exactly where it belongs.</p>
            </div>
            <div className="mt-12 grid grid-cols-1 gap-x-8 gap-y-10 sm:grid-cols-2 lg:grid-cols-4">
              {FEATURES.map((f) => (
                <div key={f.title}>
                  <span className="flex h-10 w-10 items-center justify-center rounded-lg border border-stone-200 bg-white text-emerald-700 shadow-sm">
                    <f.icon className="h-5 w-5" aria-hidden="true" />
                  </span>
                  <h3 className="mt-4 text-[15px] font-semibold text-stone-900">{f.title}</h3>
                  <p className="mt-1.5 text-sm leading-relaxed text-stone-600">{f.desc}</p>
                </div>
              ))}
            </div>
          </Reveal>
        </section>

        {/* product preview */}
        <section id="product" aria-labelledby="product-heading" className="scroll-mt-20 border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <Reveal className="grid items-center gap-12 lg:grid-cols-2">
              <div>
                <SectionLabel>Product</SectionLabel>
                <h2 id="product-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Designed for HR teams, loved by employees</h2>
                <p className="mt-4 text-stone-600">A calm, focused interface over serious machinery: tenant-isolated data, versioned payroll rules, granular role permissions and complete audit trails on every mutation.</p>
                <ul className="mt-8 space-y-3.5">
                  {PRODUCT_POINTS.map((item) => (
                    <li key={item} className="flex items-start gap-3 text-sm text-stone-700">
                      <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                        <Check className="h-3 w-3" aria-hidden="true" />
                      </span>
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              </div>
              <div className="space-y-4">
                {[
                  { icon: Clock, t: "Daily attendance sheet", d: "One screen to mark, review and correct the whole organization's day." },
                  { icon: FileText, t: "Payslip generation", d: "Compute, approve and publish — employees download from self-service instantly." },
                  { icon: Bell, t: "Notification center", d: "Approvals, expiring documents and payroll events reach the right people." },
                ].map((item) => (
                  <div key={item.t} className="rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                    <div className="flex items-start gap-4">
                      <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border border-stone-200 bg-white text-emerald-700 shadow-sm">
                        <item.icon className="h-5 w-5" aria-hidden="true" />
                      </span>
                      <div>
                        <p className="text-sm font-semibold text-stone-900">{item.t}</p>
                        <p className="text-sm text-stone-600">{item.d}</p>
                      </div>
                    </div>
                  </div>
                ))}
                <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-5">
                  <div className="flex items-start gap-3">
                    <ShieldCheck className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                    <p className="text-sm font-medium text-emerald-900">Cross-tenant isolation is enforced server-side and verified — one workspace can never read another&apos;s data.</p>
                  </div>
                </div>
              </div>
            </Reveal>
          </div>
        </section>

        {/* compliance — real payslip artifact */}
        <section id="compliance" aria-labelledby="compliance-heading" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-20 sm:px-6">
          <Reveal className="grid items-start gap-12 lg:grid-cols-12">
            <div className="lg:col-span-5">
              <SectionLabel>Compliance</SectionLabel>
              <h2 id="compliance-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Indian statutory payroll, versioned like source code</h2>
              <p className="mt-4 text-stone-600">EPF, ESIC, professional tax, TDS, gratuity and LWF are configuration, never hardcoded rates. This payslip was computed by the engine with the rule set in force for November 2026 (FY 2026-27) — the same machinery tenants run every month.</p>
              <ul className="mt-8 space-y-3.5">
                {[
                  "Every run resolves the rule versions in force for its month — March keeps March's rates, November takes the newer set automatically.",
                  "Fiscal-year changes ship as a new rule version with an effective date, not a product release your payroll waits on.",
                  "Loss-of-pay proration, mid-month joinings, §87A rebate, surcharge with marginal relief and cess are computed and shown on every payslip.",
                  "Employer contributions (EPS, EDLI, gratuity provision) are tracked as CTC — separate from employee deductions.",
                ].map((item) => (
                  <li key={item} className="flex items-start gap-3 text-sm text-stone-700">
                    <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                      <Check className="h-3 w-3" aria-hidden="true" />
                    </span>
                    <span>{item}</span>
                  </li>
                ))}
              </ul>
              <ul className="mt-8 flex flex-wrap gap-2" aria-label="Statutory defaults">
                {[["EPF", "12% + 12%"], ["ESIC", "0.75% + 3.25%"], ["PT", "state-wise"], ["TDS", "new regime"], ["Gratuity", "4.81%"], ["LWF", "configurable"]].map(([k, v]) => (
                  <li key={k} className="rounded-full bg-stone-100 px-3 py-1 text-xs text-stone-600"><span className="font-medium text-stone-800">{k}</span> · {v}</li>
                ))}
              </ul>
            </div>
            <div className="lg:col-span-7">
              <div className="overflow-hidden rounded-xl border border-stone-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04),0_16px_48px_-24px_rgba(0,0,0,0.16)]">
                <div className="flex flex-col gap-3 border-b border-stone-100 px-6 py-5 sm:flex-row sm:items-center sm:justify-between">
                  <div>
                    <p className="text-base font-semibold text-stone-900">Acme Industries Pvt. Ltd.</p>
                    <p className="text-xs text-stone-400">acme.workzenhr.in · payslip for November 2026</p>
                  </div>
                  <span className="w-fit rounded-full bg-emerald-50 px-2.5 py-1 text-[11px] font-medium text-emerald-800 ring-1 ring-inset ring-emerald-600/20">Rule set v2 · effective 1 Apr 2026</span>
                </div>
                <div className="grid grid-cols-2 gap-y-4 gap-x-6 border-b border-stone-100 px-6 py-4 text-sm sm:grid-cols-4">
                  <div><p className="text-xs text-stone-400">Employee</p><p className="mt-0.5 font-medium">Ananya Das</p></div>
                  <div><p className="text-xs text-stone-400">Employee ID</p><p className="mt-0.5">ACME-E007</p></div>
                  <div><p className="text-xs text-stone-400">Designation</p><p className="mt-0.5">Software Engineer</p></div>
                  <div><p className="text-xs text-stone-400">Payable days</p><p className="mt-0.5 tabular-nums">30 / 30</p></div>
                </div>
                <div className="grid gap-x-10 gap-y-1.5 px-6 py-5 text-sm sm:grid-cols-2">
                  <div>
                    <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-stone-400">Earnings</p>
                    <ul className="space-y-1.5">
                      {[["Basic Salary", 24000], ["House Rent Allowance", 9600], ["Conveyance Allowance", 1600], ["Medical Allowance", 1250], ["Special Allowance", 11550]].map(([n, a]) => (
                        <li key={n as string} className="flex justify-between gap-4"><span className="text-stone-600">{n}</span><span className="tabular-nums text-stone-900">₹{(a as number).toLocaleString("en-IN")}</span></li>
                      ))}
                      <li className="flex justify-between gap-4 border-t border-stone-100 pt-1.5 font-medium"><span>Gross</span><span className="tabular-nums">₹48,000</span></li>
                    </ul>
                  </div>
                  <div>
                    <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-stone-400">Deductions</p>
                    <ul className="space-y-1.5">
                      <li className="flex justify-between gap-4"><span className="text-stone-600">Provident Fund (EPF) <span className="text-stone-400">(12% of capped ₹15,000)</span></span><span className="tabular-nums text-rose-700">₹1,800</span></li>
                      <li className="flex justify-between gap-4"><span className="text-stone-600">Professional Tax <span className="text-stone-400">(Karnataka)</span></span><span className="tabular-nums text-rose-700">₹200</span></li>
                      <li className="flex justify-between gap-4"><span className="text-stone-500">ESIC — wages above ₹21,000</span><span className="tabular-nums text-stone-500">—</span></li>
                      <li className="flex justify-between gap-4"><span className="text-stone-500">TDS — §87A rebate (taxable ₹5.01L)</span><span className="tabular-nums text-stone-500">₹0</span></li>
                      <li className="flex justify-between gap-4 border-t border-stone-100 pt-1.5 font-medium"><span>Total deductions</span><span className="tabular-nums text-rose-700">₹2,000</span></li>
                    </ul>
                  </div>
                </div>
                <div className="flex items-center justify-between bg-stone-900 px-6 py-4 text-white">
                  <div>
                    <p className="text-xs text-stone-300">Net pay</p>
                    <p className="text-xs text-stone-400">Gross ₹48,000 − deductions ₹2,000 · employer cost ₹3,104</p>
                  </div>
                  <p className="text-2xl font-semibold tabular-nums">₹46,000</p>
                </div>
                <p className="px-6 py-3 text-[11px] text-stone-400">Employer contributions — EPS ₹1,250 + EPF ₹550 + EDLI ₹75 + admin ₹75, gratuity provision ₹1,154 (4.81% of basic). System-generated from versioned statutory rules.</p>
              </div>
            </div>
          </Reveal>
        </section>

        {/* how it works */}
        <section id="how" aria-labelledby="how-heading" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-20 sm:px-6">
          <Reveal>
            <div className="max-w-2xl">
              <SectionLabel>How it works</SectionLabel>
              <h2 id="how-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">From signup to salary day, without the busywork</h2>
              <p className="mt-3 text-stone-600">Three steps and you are live — every step below maps to a real, working flow in this deployment.</p>
            </div>
            <div className="relative mt-12 grid gap-10 md:grid-cols-3 md:gap-8">
              {STEPS.map((s, i) => (
                <div key={s.title} className="relative">
                  <span
                    aria-hidden="true"
                    className="absolute inset-x-0 top-5 hidden border-t border-dashed border-stone-200 md:block"
                  />
                  <span
                    aria-hidden="true"
                    className="relative z-10 flex h-10 w-10 items-center justify-center rounded-full border border-emerald-200 bg-emerald-50 text-sm font-semibold tabular-nums text-emerald-800"
                  >
                    {String(i + 1).padStart(2, "0")}
                  </span>
                  <h3 className="mt-4 text-[15px] font-semibold text-stone-900">{s.title}</h3>
                  <p className="mt-1.5 text-sm leading-relaxed text-stone-600">{s.desc}</p>
                </div>
              ))}
            </div>
          </Reveal>
        </section>

        {/* why WorkZenHR */}
        <section aria-labelledby="benefits-heading" className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <Reveal>
            <div className="max-w-2xl">
              <SectionLabel>Why WorkZenHR</SectionLabel>
              <h2 id="benefits-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Built like infrastructure, not like a spreadsheet</h2>
            </div>
            <div className="mt-12 grid gap-8 sm:grid-cols-2">
              {BENEFITS.map((b) => (
                <div key={b.title} className="flex gap-4">
                  <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-stone-100 text-stone-700">
                    <b.icon className="h-5 w-5" aria-hidden="true" />
                  </span>
                  <div>
                    <h3 className="text-[15px] font-semibold text-stone-900">{b.title}</h3>
                    <p className="mt-1 text-sm leading-relaxed text-stone-600">{b.desc}</p>
                  </div>
                </div>
              ))}
            </div>
          </Reveal>
        </section>

        {/* solutions */}
        <section id="solutions" aria-labelledby="solutions-heading" className="scroll-mt-20 border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <Reveal>
              <div className="max-w-2xl">
                <SectionLabel>Solutions</SectionLabel>
                <h2 id="solutions-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Tuned for how your industry actually works</h2>
              </div>
              <div className="mt-12 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
                {SOLUTIONS.map((s) => (
                  <div key={s.title} className="rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                    <s.icon className="h-5 w-5 text-emerald-700" aria-hidden="true" />
                    <h3 className="mt-4 text-[15px] font-semibold text-stone-900">{s.title}</h3>
                    <p className="mt-1.5 text-sm leading-relaxed text-stone-600">{s.desc}</p>
                  </div>
                ))}
              </div>
            </Reveal>
          </div>
        </section>

        {/* integrations */}
        <section aria-labelledby="integrations-heading" className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <Reveal>
            <div className="max-w-2xl">
              <SectionLabel>Integrations</SectionLabel>
              <h2 id="integrations-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Connects with your stack</h2>
            </div>
            <div className="mt-12 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {INTEGRATIONS.map((it) => (
                <div key={it.name} className="flex items-start justify-between gap-3 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                  <div>
                    <p className="text-sm font-semibold text-stone-900">{it.name}</p>
                    <p className="mt-1 text-sm text-stone-600">{it.desc}</p>
                  </div>
                  <span className="shrink-0 rounded-full bg-stone-100 px-2.5 py-0.5 text-[11px] font-medium text-stone-500">{it.tag}</span>
                </div>
              ))}
            </div>
          </Reveal>
        </section>

        {/* pricing */}
        <section id="pricing" aria-labelledby="pricing-heading" className="scroll-mt-20 border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <Reveal>
              <div className="mx-auto max-w-2xl text-center">
                <SectionLabel center>Pricing</SectionLabel>
                <h2 id="pricing-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Simple plans that grow with your team</h2>
                <p className="mt-3 text-stone-600">Start free. Upgrade when you need payroll, recruitment and analytics. Annual billing gives you two months free.</p>
              </div>
              <div className="mt-12 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
                {PLANS.map((p) => (
                  <div
                    key={p.code}
                    className={cn(
                      "relative flex flex-col rounded-xl border bg-white p-6 shadow-sm",
                      p.popular ? "border-emerald-600 ring-1 ring-emerald-600" : "border-stone-200"
                    )}
                  >
                    {p.popular && (
                      <span className="absolute -top-2.5 left-1/2 -translate-x-1/2 rounded-full bg-emerald-700 px-2.5 py-0.5 text-[11px] font-medium text-white">Most popular</span>
                    )}
                    <h3 className="text-[15px] font-semibold text-stone-900">{p.name}</h3>
                    <div className="mt-3 flex items-baseline gap-1.5">
                      <span className="text-3xl font-semibold tracking-tight text-stone-900">{p.price === 0 ? "Free" : `₹${p.price}`}</span>
                      {p.price > 0 && <span className="text-xs text-stone-500">/employee/mo</span>}
                    </div>
                    <p className="mt-1 text-xs text-stone-500">{p.max}</p>
                    <p className="mt-3 text-sm leading-relaxed text-stone-600">{p.desc}</p>
                    <ul className="mt-5 flex-1 space-y-2.5">
                      {p.features.map((f) => (
                        <li key={f} className="flex items-start gap-2.5 text-[13px] text-stone-700">
                          <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                          <span>{f}</span>
                        </li>
                      ))}
                    </ul>
                    <Button
                      className={cn("mt-6 h-9 w-full rounded-lg", p.popular ? "bg-emerald-700 hover:bg-emerald-800" : "border-stone-300 bg-white text-stone-800 hover:bg-stone-50")}
                      variant={p.popular ? "default" : "outline"}
                      onClick={() => navigate(hostUrl(WWW_HOST, `/signup?plan=${p.code}`))}
                    >
                      {p.cta}
                    </Button>
                  </div>
                ))}
              </div>
              <p className="mt-6 text-center text-xs text-stone-500">Prices in INR, exclusive of GST. Enterprise supports custom domains and SSO.</p>
            </Reveal>
          </div>
        </section>

        {/* FAQ */}
        <section id="faq" aria-labelledby="faq-heading" className="mx-auto max-w-3xl scroll-mt-20 px-4 py-20 sm:px-6">
          <Reveal>
            <div className="text-center">
              <SectionLabel center>FAQ</SectionLabel>
              <h2 id="faq-heading" className="mt-2 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Questions, answered</h2>
            </div>
            <div className="mt-10 text-left">
              <Accordion type="single" collapsible className="w-full">
                {FAQS.map((f, i) => (
                  <AccordionItem key={i} value={`q-${i}`} className="border-b-stone-200">
                    <AccordionTrigger className="py-4 text-left text-[15px] font-medium hover:no-underline">{f.q}</AccordionTrigger>
                    <AccordionContent className="text-sm leading-relaxed text-stone-600">{f.a}</AccordionContent>
                  </AccordionItem>
                ))}
              </Accordion>
            </div>
          </Reveal>
        </section>

        {/* final CTA */}
        <section aria-labelledby="final-cta-heading" className="border-t border-stone-100 bg-stone-900">
          <Reveal className="mx-auto max-w-6xl px-4 py-20 text-center sm:px-6">
            <h2 id="final-cta-heading" className="mx-auto max-w-2xl text-balance text-3xl font-semibold tracking-tight text-white sm:text-4xl">
              Your HR, organized by tomorrow morning
            </h2>
            <p className="mx-auto mt-4 max-w-xl text-stone-300">
              Create your organization, pick your workspace address and invite your team. WorkZenHR handles the rest.
            </p>
            <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Button size="lg" onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="h-11 rounded-lg bg-emerald-600 px-5 text-[15px] font-medium hover:bg-emerald-700">
                Create your workspace <ArrowRight className="ml-2 h-4 w-4" aria-hidden="true" />
              </Button>
              <Button size="lg" variant="outline" onClick={() => navigate(hostUrl(WWW_HOST, "/login"))} className="h-11 rounded-lg border-stone-600 bg-transparent px-5 text-[15px] text-stone-100 hover:bg-stone-800 hover:text-white">
                Log in to an existing workspace
              </Button>
            </div>
          </Reveal>
        </section>
      </main>

      {/* footer (sticks to bottom via mt-auto; pushed down naturally on long pages) */}
      <footer className="mt-auto border-t border-stone-100 bg-white pb-[env(safe-area-inset-bottom)]">
        <div className="mx-auto max-w-6xl px-4 py-14 sm:px-6">
          <div className="grid grid-cols-2 gap-8 sm:grid-cols-3 lg:grid-cols-5">
            <div className="col-span-2 lg:col-span-2">
              <WorkZenLogo onClick={() => navigate("/")} />
              <p className="mt-3 max-w-xs text-sm leading-relaxed text-stone-500">
                The multi-tenant HRMS platform that keeps HR calm — employees, attendance, leave, payroll, recruitment and performance, isolated per organization.
              </p>
            </div>
            {[
              { h: "Product", links: [["Features", "features"], ["How it works", "how"], ["Pricing", "pricing"], ["FAQ", "faq"]] },
              { h: "Workspace", links: [["Log in", hostUrl(WWW_HOST, "/login")], ["Start free trial", hostUrl(WWW_HOST, "/signup")], ["Platform administration", hostUrl(ADMIN_HOST, "/login")]] },
            ].map((col) => (
              <div key={col.h}>
                <p className="text-xs font-semibold uppercase tracking-wider text-stone-500">{col.h}</p>
                <ul className="mt-3 space-y-2">
                  {col.links.map(([label, target]) => (
                    <li key={label}>
                      <button
                        type="button"
                        onClick={() => (target.startsWith("/") ? navigate(target) : go(target))}
                        className="rounded-sm text-sm text-stone-600 transition-colors hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
                      >
                        {label}
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-stone-500">Trust</p>
              <ul className="mt-3 space-y-2.5 text-sm text-stone-600">
                {[
                  { icon: LockKeyhole, label: "Tenant-isolated data" },
                  { icon: ShieldCheck, label: "8-role permissions" },
                  { icon: FileText, label: "Audit trail on every change" },
                  { icon: Globe, label: "India statutory payroll" },
                ].map((t) => (
                  <li key={t.label} className="flex items-center gap-2">
                    <t.icon className="h-4 w-4 shrink-0 text-stone-400" aria-hidden="true" />
                    {t.label}
                  </li>
                ))}
              </ul>
            </div>
          </div>
          <div className="mt-12 flex flex-col items-center justify-between gap-3 border-t border-stone-100 pt-6 sm:flex-row">
            <p className="text-xs text-stone-500">© {new Date().getFullYear()} WorkZenHR · A multi-tenant HRMS SaaS platform</p>
            <div className="flex items-center gap-4 text-xs text-stone-500">
              <span>India · GST-ready invoicing</span>
              <button
                type="button"
                onClick={() => window.scrollTo({ top: 0, behavior: prefersReducedMotion() ? "auto" : "smooth" })}
                className="inline-flex items-center gap-1 rounded-sm px-1 transition-colors hover:text-stone-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
              >
                <ArrowUp className="h-4 w-4" aria-hidden="true" /> Back to top
              </button>
            </div>
          </div>
        </div>
      </footer>
    </div>
  )
}
