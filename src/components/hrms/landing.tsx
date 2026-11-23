"use client"
// Marketing website — premium minimalist design (Linear/Stripe-inspired):
// white canvas, stone neutrals, single emerald accent. One orchestrated
// load-reveal in the hero; everything below the fold is deliberately still.
// No tracked-out caps eyebrows, no decorative arrows on CTAs, no middle-dot
// meta strings — sentence-case labels and plain sentences carry the chrome.
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from "@/components/ui/accordion"
import { Button } from "@/components/ui/button"
import {
  Users, CalendarCheck, PlaneTakeoff, Wallet, UserSearch, Target, Smartphone, BarChart3,
  ArrowUp, ArrowRight, Check, ShieldCheck, Zap, Globe, Clock, FileText, Bell, LockKeyhole, Megaphone,
  Menu, X, Cpu, Factory, Briefcase, Store,
} from "lucide-react"
import { useEffect, useState, type ReactNode } from "react"
import { cn } from "@/lib/utils"
import type { Session } from "@/components/hrms/app-root"
import { WorkZenLogo } from "@/components/hrms/logo"
import { Reveal } from "@/components/hrms/primitives"
import { FAQS } from "@/lib/marketing-content"
import { ADMIN_HOST, WWW_HOST, hostUrl, tenantHost } from "@/lib/host"

// Section label above headings — sentence case, quiet, wayfinding only.
// (No tracked-out caps, no section numbers: the sections aren't sequences,
// and numbered/caps eyebrows are the default chrome this design avoids.)
function SectionLabel({ children }: { children: ReactNode }) {
  return <p className="text-[13px] font-medium text-stone-500">{children}</p>
}


const NAV_SECTIONS = [
  { id: "features", label: "Features" },
  { id: "product", label: "Product" },
  { id: "how", label: "How it works" },
  { id: "compliance", label: "Compliance" },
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

// Current FY default values shipped as versioned, editable PayrollRule rows —
// the engine reads configuration, never hardcoded rates.
const STATUTORY = [
  {
    code: "EPF", name: "Provident Fund (EPF)",
    lines: ["Employee 12% of basic", "Employer 12% matched", "Wage ceiling ₹15,000/month"],
    note: "Applicable when basic ≤ ceiling; employer share excludes pension split.",
  },
  {
    code: "ESIC", name: "Employee State Insurance",
    lines: ["Employee 0.75% of gross", "Employer 3.25%", "Gross ceiling ₹21,000/month"],
    note: "Auto-applies below the ceiling; above it, contributions stop.",
  },
  {
    code: "PT", name: "Professional Tax",
    lines: ["State-wise slab configuration", "Example: ₹200 above ₹12,000 gross", "Per-state, per-month slabs"],
    note: "Ship the default slab set, then configure your state exactly.",
  },
  {
    code: "TDS", name: "TDS on salary (new regime)",
    lines: ["FY 2025-26 slabs, 0–30%", "₹75,000 standard deduction", "Withheld monthly, shown on payslips"],
    note: "Simplified annualization today; exemption declarations on the roadmap.",
  },
]

const PLANS = [
  {
    code: "STARTER", name: "Starter", price: 0, unit: "forever", max: "Up to 10 employees",
    desc: "Get your team organized with core HR, attendance and leave.",
    features: ["Core HR & employee records", "Attendance & leave management", "Employee self-service", "Holidays & announcements", "Community support"],
    cta: "Start free",
  },
  {
    code: "PROFESSIONAL", name: "Professional", price: 249, unit: "per employee / month", max: "Unlimited employees",
    desc: "Everything in Starter plus payroll, shifts and standard reporting.",
    features: ["Everything in Starter", "Payroll engine & payslips", "EPF / ESIC / PT / TDS rules", "Shifts & overtime", "Standard reports & CSV export", "Email support"],
    cta: "Start 14-day trial", popular: true,
  },
  {
    code: "BUSINESS", name: "Business", price: 449, unit: "per employee / month", max: "Unlimited employees",
    desc: "Advanced HR operations: recruitment, performance and documents.",
    features: ["Everything in Professional", "Recruitment & applicant tracking", "Performance reviews & goals", "Document vault with access control", "Advanced analytics", "Priority support"],
    cta: "Start 14-day trial",
  },
  {
    code: "ENTERPRISE", name: "Enterprise", price: 699, unit: "per employee / month", max: "Unlimited employees",
    desc: "For large organizations with advanced security and control needs.",
    features: ["Everything in Business", "SSO & SCIM provisioning", "Custom domain mapping", "Audit exports & DPA", "Dedicated success manager", "99.9% uptime SLA"],
    cta: "Talk to us",
  },
]



// ---------- hero dashboard mock (pure HTML, no images) ----------
function DashboardMock() {
  return (
    <div aria-hidden="true" className="overflow-hidden rounded-lg border border-stone-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04),0_12px_32px_-16px_rgba(0,0,0,0.12)]">
      <div className="flex items-center gap-1.5 border-b border-stone-100 bg-stone-50 px-4 py-2.5">
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="ml-3 hidden rounded-md border border-stone-200 bg-white px-2.5 py-1 text-[11px] text-stone-400 sm:block">acme.workzenhr.in</span>
      </div>
      <div className="grid grid-cols-1 md:grid-cols-[190px_1fr]">
        <div className="hidden border-r border-stone-100 p-3 md:block">
          <div className="mb-3 flex items-center gap-2 px-2">
            <span className="h-6 w-6 rounded-md bg-emerald-700" />
            <div className="h-2.5 w-20 rounded bg-stone-200" />
          </div>
          {["Dashboard", "Employees", "Attendance", "Leave", "Payroll", "Recruitment", "Reports"].map((item, i) => (
            <div key={item} className={cn("mb-1 flex items-center gap-2.5 rounded-md px-2.5 py-1.5 text-[12px]", i === 0 ? "bg-emerald-50 font-medium text-emerald-800" : "text-stone-500")}>
              <span className={cn("h-1.5 w-1.5 rounded-full", i === 0 ? "bg-emerald-600" : "bg-stone-300")} />
              {item}
            </div>
          ))}
        </div>
        <div className="p-4 sm:p-5">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-semibold text-stone-900">October at a glance</p>
              <p className="mt-0.5 text-[11px] text-stone-500">Updated 09:41 IST</p>
            </div>
            <div className="h-7 w-20 rounded-md bg-emerald-600" />
          </div>
          <div className="mt-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
            {[
              { l: "Employees", v: "15", t: "text-stone-900" },
              { l: "Present today", v: "11", t: "text-emerald-700" },
              { l: "On leave", v: "2", t: "text-stone-900" },
              { l: "Pending approvals", v: "3", t: "text-stone-900" },
            ].map((s) => (
              <div key={s.l} className="rounded-lg border border-stone-100 p-3">
                <p className="text-[11px] font-medium text-stone-500">{s.l}</p>
                <p className={cn("mt-1.5 text-xl font-semibold tabular-nums", s.t)}>{s.v}</p>
              </div>
            ))}
          </div>
          <div className="mt-4 grid gap-3 lg:grid-cols-5">
            <div className="rounded-lg border border-stone-100 p-3 lg:col-span-3">
              <div className="mb-3 flex items-center justify-between">
                <p className="text-[11px] font-medium text-stone-500">Attendance (last 14 days)</p>
                <span className="text-[10px] tabular-nums text-stone-500">84.6%</span>
              </div>
              <div className="flex h-24 items-end gap-1.5">
                {[42, 58, 45, 70, 62, 78, 55, 82, 68, 74, 60, 88, 72, 64].map((h, i) => (
                  <div key={i} className={cn("flex-1 rounded-sm", i === 13 ? "bg-emerald-600" : "bg-stone-300")} style={{ height: `${h}%` }} />
                ))}
              </div>
              <div className="mt-1.5 flex justify-between border-t border-stone-100 pt-1.5 text-[9px] font-medium text-stone-400">
                <span className="tabular-nums">Mon 7</span>
                <span className="tabular-nums">Wed 9</span>
                <span className="tabular-nums">Fri 11</span>
                <span className="tabular-nums">Tue 15</span>
              </div>
            </div>
            <div className="rounded-lg border border-stone-100 p-3 lg:col-span-2">
              <p className="text-[11px] font-medium text-stone-500">Payroll (October)</p>
              <dl className="mt-2 space-y-1.5">
                {[
                  ["EPF employee share", "₹27,600"],
                  ["ESIC", "₹4,120"],
                  ["Professional tax", "₹2,400"],
                  ["TDS", "₹18,908"],
                ].map(([k, v]) => (
                  <div key={k} className="flex items-baseline justify-between gap-4 text-[12px]">
                    <dt className="text-stone-500">{k}</dt>
                    <dd className="tabular-nums text-stone-700">{v}</dd>
                  </div>
                ))}
                <div className="flex items-baseline justify-between gap-4 border-t border-stone-100 pt-2 text-[12px]">
                  <dt className="font-medium text-stone-900">Net pay</dt>
                  <dd className="font-semibold tabular-nums text-emerald-700">₹4,98,172</dd>
                </div>
              </dl>
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}

// ---------- payslip artifact (compliance section) ----------
// The one bold moment on the page: a real payslip computed exactly the way the
// engine computes it — ceilings applied, employer share separated, version
// stamp and audit line included. Every number reconciles with the statutory
// rules shown further down (EPF 12% of ₹14,500 basic, ESIC stopped above the
// ₹21,000 gross ceiling, PT ₹200, TDS nil under the rebate threshold).
function PayslipMock() {
  return (
    <div aria-hidden="true" className="overflow-hidden rounded-lg border border-stone-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04),0_12px_32px_-16px_rgba(0,0,0,0.12)]">
      <div className="flex flex-col gap-3 border-b border-stone-100 px-5 py-4 sm:flex-row sm:items-start sm:justify-between sm:gap-4 sm:px-6">
        <div>
          <p className="text-[13px] font-medium text-stone-500">Payslip for October 2025</p>
          <p className="mt-0.5 text-sm font-semibold text-stone-900">Ananya Sharma</p>
          <p className="text-xs text-stone-500">Accounts Executive, Acme Industries</p>
        </div>
        <span className="self-start rounded-md bg-stone-100 px-2 py-1 text-[11px] font-medium text-stone-600 sm:shrink-0">Rule set v3, effective 1 Apr 2025</span>
      </div>
      <div className="grid sm:grid-cols-2 sm:divide-x sm:divide-stone-100">
        <div className="px-5 py-4 sm:px-6">
          <p className="text-xs font-medium text-stone-500">Earnings</p>
          <dl className="mt-2.5 space-y-2">
            <div className="flex items-start justify-between gap-4 text-[13px]"><dt className="text-stone-600">Basic</dt><dd className="tabular-nums text-stone-900">₹14,500</dd></div>
            <div className="flex items-start justify-between gap-4 text-[13px]"><dt className="text-stone-600">HRA</dt><dd className="tabular-nums text-stone-900">₹7,250</dd></div>
            <div className="flex items-start justify-between gap-4 text-[13px]"><dt className="text-stone-600">Special allowance</dt><dd className="tabular-nums text-stone-900">₹6,850</dd></div>
            <div className="flex items-baseline justify-between gap-4 border-t border-stone-100 pt-2 text-[13px]"><dt className="font-medium text-stone-900">Gross earnings</dt><dd className="font-semibold tabular-nums text-stone-900">₹28,600</dd></div>
          </dl>
        </div>
        <div className="border-t border-stone-100 px-5 py-4 sm:border-t-0 sm:px-6">
          <p className="text-xs font-medium text-stone-500">Deductions</p>
          <dl className="mt-2.5 space-y-2">
            <div className="flex items-start justify-between gap-4 text-[13px]">
              <dt className="text-stone-600">EPF, employee share (12% of basic)</dt>
              <dd className="shrink-0 tabular-nums text-stone-900">₹1,740</dd>
            </div>
            <div className="flex items-start justify-between gap-4 text-[13px]">
              <dt className="text-stone-600">ESIC<span className="block text-[11px] leading-snug text-stone-500">Gross is above the ₹21,000 ceiling</span></dt>
              <dd className="shrink-0 tabular-nums text-stone-500">—</dd>
            </div>
            <div className="flex items-start justify-between gap-4 text-[13px]">
              <dt className="text-stone-600">Professional tax (Maharashtra)</dt>
              <dd className="shrink-0 tabular-nums text-stone-900">₹200</dd>
            </div>
            <div className="flex items-start justify-between gap-4 text-[13px]">
              <dt className="text-stone-600">TDS, new regime<span className="block text-[11px] leading-snug text-stone-500">Annual income below the rebate threshold</span></dt>
              <dd className="shrink-0 tabular-nums text-stone-500">₹0</dd>
            </div>
            <div className="flex items-baseline justify-between gap-4 border-t border-stone-100 pt-2 text-[13px]">
              <dt className="font-medium text-stone-900">Total deductions</dt>
              <dd className="font-semibold tabular-nums text-stone-900">₹1,940</dd>
            </div>
          </dl>
        </div>
      </div>
      <div className="border-t border-stone-200 px-5 py-4 sm:px-6">
        <div className="flex items-baseline justify-between gap-4">
          <p className="text-sm font-semibold text-stone-900">Net pay for October</p>
          <p className="text-2xl font-semibold tabular-nums tracking-tight text-emerald-700">₹26,660</p>
        </div>
        <p className="mt-1.5 text-xs text-stone-500">The employer EPF of ₹1,740 is matched separately and paid to EPFO; it is never deducted from salary.</p>
      </div>
      <div className="border-t border-stone-100 bg-stone-50 px-5 py-3 sm:px-6">
        <p className="text-[11px] leading-relaxed text-stone-500">Computed 31 Oct, 18:04 IST from rule set v3. Approved by Rohan Mehta (HR admin) and published to Ananya&apos;s self-service the same evening.</p>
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
    window.addEventListener("scroll", onScroll, { passive: true })
    return () => window.removeEventListener("scroll", onScroll)
  }, [])

  const go = (id: string) => {
    setMenuOpen(false)
    document.getElementById(id)?.scrollIntoView({ behavior: prefersReducedMotion() ? "auto" : "smooth" })
  }

  return (
    <div className="flex min-h-screen flex-col bg-white text-stone-900">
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
              <button type="button" key={s.id} onClick={() => go(s.id)} className="rounded-md px-3 py-2.5 text-sm text-stone-600 transition-colors hover:bg-stone-100 hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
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
          <div className="mx-auto max-w-6xl px-4 pb-20 pt-20 sm:px-6 sm:pt-28">
            <Reveal className="mx-auto max-w-3xl text-center">
              <span className="inline-flex items-center gap-2 rounded-full border border-stone-200 bg-white px-3.5 py-1.5 text-[13px] text-stone-600">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" aria-hidden="true" />
                Multi-tenant HRMS · organization-isolated workspaces
              </span>
              <h1 id="hero-heading" className="mt-6 text-balance text-4xl font-semibold leading-[1.12] tracking-tight text-stone-900 sm:text-6xl">
                HR operations that run themselves — <span className="text-emerald-700">down to the payslip.</span>
              </h1>
              <p className="mx-auto mt-5 max-w-xl text-pretty text-base leading-relaxed text-stone-600 sm:text-lg">
                One secure workspace per organization for employees, attendance, leave, recruitment
                and performance. Payroll computes EPF, ESIC, PT and TDS from versioned statutory
                rules — never hardcoded rates.
              </p>
              <div className="mt-8 flex flex-col justify-center gap-3 sm:flex-row">
                <Button size="lg" onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="h-12 bg-emerald-700 px-7 text-[15px] font-medium shadow-[0_1px_2px_rgba(0,0,0,0.12)] hover:bg-emerald-800">
                  Get started free <ArrowRight className="ml-0.5 h-4 w-4" aria-hidden="true" />
                </Button>
                <Button size="lg" variant="outline" onClick={() => go("product")} className="h-12 border-stone-300 px-7 text-[15px] text-stone-700 hover:bg-stone-50">
                  See the product
                </Button>
              </div>
              <p className="mt-5 text-[13px] text-stone-500">Free Starter plan · No credit card · Provisioned in under a minute</p>
              <div className="mt-8 border-t border-stone-100 pt-5">
                <p className="text-xs font-medium text-stone-500">Every workspace ships with FY 2025-26 statutory defaults</p>
                <ul className="mt-3 flex flex-wrap justify-center gap-2" aria-label="Statutory defaults">
                  {["EPF 12%", "ESIC 0.75% + 3.25%", "PT state slabs", "TDS 0–30%"].map((c) => (
                    <li key={c} className="rounded-md border border-stone-200 px-2.5 py-1 text-xs text-stone-700">{c}</li>
                  ))}
                </ul>
              </div>
            </Reveal>
            <Reveal delayMs={80} className="mx-auto mt-16 w-full max-w-[1060px]">
              <DashboardMock />
            </Reveal>
          </div>
        </section>

        {/* trusted by */}
        <section className="border-y border-stone-100 bg-stone-50" aria-label="Workspaces running on WorkZenHR">
          <div className="mx-auto max-w-6xl px-4 py-7 sm:px-6">
            <div className="flex flex-col gap-2.5 sm:flex-row sm:items-baseline sm:justify-between sm:gap-8">
              <p className="text-[13px] font-medium text-stone-500">Workspaces running on WorkZenHR</p>
              <p className="text-[15px] font-semibold tracking-tight text-stone-600">
                Acme Industries, Technova Labs, Northwind Trading
                <span className="ml-2 text-[13px] font-medium text-stone-500">+ your organization</span>
              </p>
            </div>
            <p className="mt-2.5 text-xs text-stone-500 sm:text-right">Demo workspaces included in this deployment — sign up to add yours.</p>
          </div>
        </section>

        {/* features */}
        <section id="features" aria-labelledby="features-heading" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-24 sm:px-6">
          <div className="grid gap-12 lg:grid-cols-12 lg:gap-16">
            <div className="lg:col-span-5">
              <SectionLabel>Features</SectionLabel>
              <h2 id="features-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Every module your HR team runs on, one system</h2>
              <p className="mt-4 text-[15px] leading-relaxed text-stone-600">From the first offer letter to every month-end payroll — with permissions that keep sensitive data exactly where it belongs.</p>
              <p className="mt-8 border-t border-stone-100 pt-4 text-xs leading-relaxed text-stone-500">
                Eight modules, one workspace. Core HR, attendance and leave run on every plan; payroll, recruitment and performance unlock as you grow.
              </p>
            </div>
            <div className="grid gap-x-10 sm:grid-cols-2 lg:col-span-7">
              {FEATURES.map((f) => (
                <div key={f.title} className="border-t border-stone-200 py-5">
                  <div className="flex items-center gap-2.5">
                    <f.icon className="h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                    <h3 className="text-[15px] font-semibold text-stone-900">{f.title}</h3>
                  </div>
                  <p className="mt-2 text-[13px] leading-relaxed text-stone-600">{f.desc}</p>
                </div>
              ))}
            </div>
          </div>
        </section>

        {/* product preview */}
        <section id="product" aria-labelledby="product-heading" className="scroll-mt-20 border-y border-stone-100 bg-stone-50">
          <div className="mx-auto max-w-6xl px-4 py-24 sm:px-6">
            <div className="grid gap-12 lg:grid-cols-12 lg:gap-16">
              <div className="lg:col-span-5">
                <SectionLabel>Product</SectionLabel>
                <h2 id="product-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Powerful for HR teams. Simple for everyone else.</h2>
                <p className="mt-4 text-[15px] leading-relaxed text-stone-600">A calm, focused interface over serious machinery: tenant-isolated data, versioned payroll rules, granular role permissions and complete audit trails on every mutation.</p>
                <ul className="mt-8 space-y-3 border-t border-stone-200 pt-6">
                  {[
                    "Workspace-per-organization with server-side tenant resolution",
                    "Role-based access across 8 default roles and every module",
                    "Attendance engine extensible to biometric and GPS sources",
                    "Payslips published straight to employee self-service",
                    "Audit logs for platform and workspace actions",
                  ].map((item) => (
                    <li key={item} className="flex items-start gap-3 text-sm text-stone-700">
                      <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              </div>
              <div className="lg:col-span-7">
                <div className="overflow-hidden rounded-lg border border-stone-200 bg-white shadow-sm">
                  <div className="border-b border-stone-100 px-5 py-3.5">
                    <p className="text-[13px] font-medium text-stone-500">Inside the workspace</p>
                  </div>
                  <div className="divide-y divide-stone-100">
                    {[
                      { icon: Clock, t: "Daily attendance sheet", d: "One screen to mark, review and correct the whole organization's day." },
                      { icon: FileText, t: "Payslip generation", d: "Compute, approve and publish — employees download from self-service instantly." },
                      { icon: Bell, t: "Notification center", d: "Approvals, expiring documents and payroll events reach the right people." },
                      { icon: Megaphone, t: "Announcements & documents", d: "Company-wide announcements and a document vault with per-role access." },
                    ].map((item) => (
                      <div key={item.t} className="flex items-start gap-4 px-5 py-4">
                        <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-stone-100 text-stone-700">
                          <item.icon className="h-4 w-4" aria-hidden="true" />
                        </span>
                        <div>
                          <p className="text-sm font-semibold text-stone-900">{item.t}</p>
                          <p className="mt-0.5 text-[13px] leading-relaxed text-stone-600">{item.d}</p>
                        </div>
                      </div>
                    ))}
                  </div>
                  <div className="flex items-start gap-3 border-t border-emerald-200 bg-emerald-50/60 px-5 py-4">
                    <ShieldCheck className="mt-0.5 h-4 w-4 shrink-0 text-emerald-800" aria-hidden="true" />
                    <p className="text-[13px] leading-relaxed text-emerald-900">Cross-tenant isolation is enforced server-side and verified — one workspace can never read another&apos;s data.</p>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* how it works */}
        <section id="how" aria-labelledby="how-heading" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-20 sm:px-6">
          <div className="max-w-2xl">
            <SectionLabel>How it works</SectionLabel>
            <h2 id="how-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">From signup to salary day, without the busywork</h2>
            <p className="mt-4 text-[15px] leading-relaxed text-stone-600">Three steps and you are live — every step below maps to a real, working flow in this deployment.</p>
          </div>
          <div className="mt-12 grid gap-10 md:grid-cols-3 md:gap-8">
            {STEPS.map((s, i) => (
              <div key={s.title} className="relative">
                {i < STEPS.length - 1 && (
                  <span
                    aria-hidden="true"
                    className="absolute left-[54px] right-[-2rem] top-[21px] hidden border-t border-dashed border-stone-300 md:block"
                  />
                )}
                <span
                  aria-hidden="true"
                  className="relative z-10 flex h-11 w-11 items-center justify-center rounded-full bg-emerald-50 text-sm font-semibold tabular-nums text-emerald-700 ring-1 ring-emerald-600/15"
                >
                  {String(i + 1).padStart(2, "0")}
                </span>
                <h3 className="mt-5 text-[15px] font-semibold text-stone-900">{s.title}</h3>
                <p className="mt-1.5 text-[13px] leading-relaxed text-stone-600">{s.desc}</p>
              </div>
            ))}
          </div>
        </section>

        {/* benefits */}
        <section aria-labelledby="benefits-heading" className="mx-auto max-w-6xl px-4 py-24 sm:px-6">
          <div className="grid gap-12 lg:grid-cols-12 lg:gap-16">
            <div className="lg:col-span-4">
              <SectionLabel>Why WorkZenHR</SectionLabel>
              <h2 id="benefits-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Built like infrastructure, not like a spreadsheet</h2>
              <p className="mt-4 text-[15px] leading-relaxed text-stone-600">The properties that carry across every module — isolation, sane defaults, real permissions, and compliance you can audit.</p>
            </div>
            <div className="lg:col-span-8">
              {BENEFITS.map((b) => (
                <div key={b.title} className="flex gap-4 border-t border-stone-200 py-6">
                  <b.icon className="mt-0.5 h-4 w-4 shrink-0 text-stone-700" aria-hidden="true" />
                  <div>
                    <h3 className="text-[15px] font-semibold text-stone-900">{b.title}</h3>
                    <p className="mt-1 text-[13px] leading-relaxed text-stone-600">{b.desc}</p>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </section>

        {/* solutions */}
        <section id="solutions" aria-labelledby="solutions-heading" className="scroll-mt-20 border-y border-stone-100 bg-stone-50">
          <div className="mx-auto max-w-6xl px-4 py-24 sm:px-6">
            <div className="max-w-2xl">
              <SectionLabel>Solutions</SectionLabel>
              <h2 id="solutions-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Tuned for how your industry actually works</h2>
            </div>
            <div className="mt-12 grid gap-x-12 sm:grid-cols-2">
              {SOLUTIONS.map((s) => (
                <div key={s.title} className="border-t border-stone-300 py-6">
                  <s.icon className="h-4 w-4 text-stone-700" aria-hidden="true" />
                  <h3 className="mt-3 text-[15px] font-semibold text-stone-900">{s.title}</h3>
                  <p className="mt-1.5 text-[13px] leading-relaxed text-stone-600">{s.desc}</p>
                </div>
              ))}
            </div>
          </div>
        </section>

        {/* india compliance */}
        <section id="compliance" aria-labelledby="compliance-heading" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-24 sm:px-6">
          <div className="grid gap-12 lg:grid-cols-12 lg:gap-16">
            <div className="lg:col-span-5">
              <SectionLabel>India compliance</SectionLabel>
              <h2 id="compliance-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Statutory payroll that keeps up with the law</h2>
              <p className="mt-4 text-[15px] leading-relaxed text-stone-600">
                EPF, ESIC, Professional Tax and TDS are <strong className="font-medium text-stone-800">versioned, effective-dated configuration</strong> — not
                hardcoded rates. When a notification changes a slab, you update the rule the same day; every run is computed from the active version and printed
                line-by-line on the payslip.
              </p>
              <p className="mt-8 border-t border-stone-100 pt-4 text-xs leading-relaxed text-stone-500">
                The payslip beside this text is a demo employee&apos;s October run, computed exactly the way the engine computes it. Watch where the rules bite:
                EPF applies because basic sits inside the ₹15,000 ceiling, ESIC stops above ₹21,000 gross, and TDS lands at zero under the rebate threshold.
              </p>
            </div>
            <div className="lg:col-span-7">
              <PayslipMock />
            </div>
          </div>
          <div className="mt-16 border-t border-stone-200">
            {STATUTORY.map((s) => (
              <div key={s.code} className="grid gap-x-10 gap-y-3 border-b border-stone-100 py-6 lg:grid-cols-12">
                <div className="lg:col-span-3">
                  <span className="rounded-md bg-stone-100 px-2 py-0.5 text-[11px] font-semibold text-stone-600">{s.code}</span>
                  <h3 className="mt-2 text-[15px] font-semibold leading-snug text-stone-900">{s.name}</h3>
                </div>
                <ul className="space-y-1.5 lg:col-span-6">
                  {s.lines.map((l) => (
                    <li key={l} className="text-[13px] leading-relaxed tabular-nums text-stone-700">{l}</li>
                  ))}
                </ul>
                <p className="text-xs leading-relaxed text-stone-500 lg:col-span-3">{s.note}</p>
              </div>
            ))}
          </div>
          <div className="mt-8 rounded-lg border border-emerald-200 bg-emerald-50/60 p-5">
            <p className="text-sm leading-relaxed text-emerald-900">
              Every rule change is audit-logged with who changed it and when, and each payslip records the rule set version it was computed from.
            </p>
          </div>
          <div className="mt-4">
            <p className="text-xs leading-relaxed text-stone-500">
              Compliance note: default slabs ship with FY 2025-26 values. Payroll requires a compliance review before production go-live — slabs change every fiscal year and PT varies by state.
            </p>
          </div>
        </section>

        {/* integrations */}
        <section aria-labelledby="integrations-heading" className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <div className="max-w-2xl">
            <SectionLabel>Integrations</SectionLabel>
            <h2 id="integrations-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Connects with your stack</h2>
          </div>
          <div className="mt-12 border-t border-stone-200">
            <ul className="divide-y divide-stone-100">
              {INTEGRATIONS.map((it) => (
                <li key={it.name} className="flex flex-col gap-1 py-5 sm:flex-row sm:items-baseline sm:justify-between sm:gap-8">
                  <div>
                    <p className="text-sm font-semibold text-stone-900">{it.name}</p>
                    <p className="mt-0.5 text-[13px] text-stone-600">{it.desc}</p>
                  </div>
                  <span className={cn("shrink-0 text-xs font-medium sm:text-right", it.tag === "Available" ? "text-emerald-700" : "text-stone-500")}>{it.tag}</span>
                </li>
              ))}
            </ul>
          </div>
        </section>

        {/* pricing */}
        <section id="pricing" aria-labelledby="pricing-heading" className="scroll-mt-20 border-y border-stone-100 bg-stone-50">
          <div className="mx-auto max-w-6xl px-4 py-24 sm:px-6">
            <div className="max-w-2xl">
              <SectionLabel>Pricing</SectionLabel>
              <h2 id="pricing-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Start free. Pay when payroll goes live.</h2>
              <p className="mt-4 text-[15px] leading-relaxed text-stone-600">Starter is free forever. Add payroll, recruitment and analytics when you need them; annual billing gives you two months free.</p>
            </div>
            <div className="mt-12 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
              {PLANS.map((p) => (
                <div
                  key={p.code}
                  className={cn(
                    "flex flex-col rounded-lg border bg-white p-6 shadow-sm",
                    p.popular ? "border-emerald-600 ring-1 ring-emerald-600" : "border-stone-200",
                  )}
                >
                  <div className="flex items-center justify-between gap-2">
                    <h3 className="text-[15px] font-semibold text-stone-900">{p.name}</h3>
                    {p.popular && <span className="rounded-md bg-emerald-700 px-2 py-0.5 text-[11px] font-medium text-white">Most popular</span>}
                  </div>
                  <div className="mt-3 flex items-baseline gap-1.5">
                    <span className="text-3xl font-semibold tabular-nums tracking-tight text-stone-900">{p.price === 0 ? "Free" : `₹${p.price}`}</span>
                    {p.price > 0 && <span className="text-xs text-stone-500">/employee/mo</span>}
                  </div>
                  <p className="mt-1 text-xs text-stone-500">{p.max}</p>
                  <p className="mt-3 text-[13px] leading-relaxed text-stone-600">{p.desc}</p>
                  <ul className="mt-5 flex-1 space-y-2.5 border-t border-stone-100 pt-5">
                    {p.features.map((f) => (
                      <li key={f} className="flex items-start gap-2.5 text-[13px] text-stone-700">
                        <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                        <span>{f}</span>
                      </li>
                    ))}
                  </ul>
                  <Button
                    className={cn("mt-6 h-11 w-full", p.popular ? "bg-emerald-700 hover:bg-emerald-800" : "border-stone-300 bg-white text-stone-800 hover:bg-stone-50")}
                    variant={p.popular ? "default" : "outline"}
                    onClick={() => navigate(hostUrl(WWW_HOST, `/signup?plan=${p.code}`))}
                  >
                    {p.cta}
                  </Button>
                </div>
              ))}
            </div>
            <div className="mt-6">
              <p className="text-xs text-stone-500">Prices in INR, exclusive of GST. Enterprise supports custom domains and SSO.</p>
            </div>
          </div>
        </section>

        {/* FAQ */}
        <section id="faq" aria-labelledby="faq-heading" className="mx-auto max-w-3xl scroll-mt-20 px-4 py-20 sm:px-6">
          <div className="text-center">
            <SectionLabel>FAQ</SectionLabel>
            <h2 id="faq-heading" className="mt-3 text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">Questions, answered</h2>
          </div>
          <div className="mt-10 text-left">
              <Accordion type="single" collapsible className="w-full">
                {FAQS.map((f, i) => (
                  <AccordionItem key={i} value={`q-${i}`} className="border-b-stone-200">
                    <AccordionTrigger className="py-5 text-left text-[15px] font-medium hover:no-underline">{f.q}</AccordionTrigger>
                    <AccordionContent className="text-sm leading-relaxed text-stone-600">{f.a}</AccordionContent>
                  </AccordionItem>
                ))}
              </Accordion>
          </div>
        </section>
        {/* final CTA */}
        <section aria-labelledby="final-cta-heading" className="border-t border-stone-100 bg-stone-900">
          <div className="mx-auto max-w-3xl px-4 py-24 text-center sm:px-6">
            <h2 id="final-cta-heading" className="text-balance text-3xl font-semibold tracking-tight text-white sm:text-4xl">
              Your HR, organized by tomorrow morning
            </h2>
            <p className="mx-auto mt-4 max-w-xl text-sm leading-relaxed text-stone-300">
              Create your organization, pick your workspace address and invite your team. WorkZenHR handles the rest.
            </p>
            <div className="mt-8 flex flex-col justify-center gap-3 sm:flex-row">
              <Button size="lg" onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="h-12 bg-emerald-600 px-7 text-[15px] font-medium hover:bg-emerald-700">
                Create your workspace <ArrowRight className="ml-0.5 h-4 w-4" aria-hidden="true" />
              </Button>
              <Button size="lg" variant="outline" onClick={() => navigate(hostUrl(WWW_HOST, "/login"))} className="h-12 border-stone-600 bg-transparent px-7 text-[15px] text-stone-100 hover:bg-stone-800 hover:text-white">
                Log in to an existing workspace
              </Button>
            </div>
          </div>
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
                <p className="text-[13px] font-semibold text-stone-700">{col.h}</p>
                <ul className="mt-3 space-y-2">
                  {col.links.map(([label, target]) => (
                    <li key={label}>
                      <button
                        type="button"
                        onClick={() => (target.startsWith("/") ? navigate(target) : go(target))}
                        className="inline-flex min-h-[44px] items-center rounded-md text-sm text-stone-600 transition-colors hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
                      >
                        {label}
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
            <div>
              <p className="text-[13px] font-semibold text-stone-700">Trust</p>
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
            <p className="text-xs text-stone-500">© {new Date().getFullYear()} WorkZenHR. A multi-tenant HRMS for Indian organizations.</p>
            <div className="flex items-center gap-4 text-xs text-stone-500">
              <span>GST-ready invoicing for Indian payroll</span>
              <button
                type="button"
                onClick={() => window.scrollTo({ top: 0, behavior: prefersReducedMotion() ? "auto" : "smooth" })}
                className="inline-flex min-h-[44px] items-center gap-1 rounded-md px-1 transition-colors hover:text-stone-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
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
