"use client"
// Marketing website — premium minimalist SaaS design (Linear/Stripe-inspired):
// white canvas, stone neutrals, single emerald accent, restrained motion.
import { motion, useReducedMotion } from "framer-motion"
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from "@/components/ui/accordion"
import { Button } from "@/components/ui/button"
import {
  Users, CalendarCheck, PlaneTakeoff, Wallet, UserSearch, Target, Smartphone, BarChart3,
  ArrowRight, ArrowUp, Check, ShieldCheck, Zap, Globe, Clock, FileText, Bell, LockKeyhole,
  Menu, X, ChevronRight, Cpu, Factory, Briefcase, Store,
} from "lucide-react"
import { useEffect, useState } from "react"
import { cn } from "@/lib/utils"
import type { Session } from "@/components/hrms/app-root"
import { WorkZenLogo } from "@/components/hrms/logo"
import { FAQS } from "@/lib/marketing-content"
import { ADMIN_HOST, WWW_HOST, hostUrl, tenantHost } from "@/lib/host"

const fadeUp = {
  initial: { opacity: 0, y: 14 },
  whileInView: { opacity: 1, y: 0 },
  viewport: { once: true, margin: "-60px" },
  transition: { duration: 0.5, ease: [0.22, 1, 0.36, 1] as const },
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
    <div aria-hidden="true" className="overflow-hidden rounded-xl border border-stone-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04),0_12px_40px_-12px_rgba(0,0,0,0.12)]">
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
            <div className="h-2.5 w-20 rounded bg-stone-200" />
          </div>
          {["Dashboard", "Employees", "Attendance", "Leave", "Payroll", "Recruitment", "Reports"].map((item, i) => (
            <div key={item} className={cn("mb-1 flex items-center gap-2.5 rounded-md px-2.5 py-1.5 text-[12px]", i === 0 ? "bg-emerald-50 font-medium text-emerald-800" : "text-stone-500")}>
              <span className={cn("h-2 w-2 rounded-full", i === 0 ? "bg-emerald-600" : "bg-stone-300")} />
              {item}
            </div>
          ))}
        </div>
        <div className="p-4 sm:p-5">
          <div className="flex items-center justify-between">
            <div>
              <div className="h-3 w-28 rounded bg-stone-300" />
              <div className="mt-1.5 h-2 w-40 rounded bg-stone-100" />
            </div>
            <div className="h-7 w-20 rounded-md bg-emerald-600" />
          </div>
          <div className="mt-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
            {[
              { l: "Total employees", v: "15", t: "text-stone-900" },
              { l: "Present today", v: "11", t: "text-emerald-700" },
              { l: "On leave", v: "2", t: "text-stone-900" },
              { l: "Pending approvals", v: "3", t: "text-stone-900" },
            ].map((s) => (
              <div key={s.l} className="rounded-lg border border-stone-100 p-3">
                <div className="h-1.5 w-16 rounded bg-stone-200" />
                <div className={cn("mt-2 text-xl font-semibold tabular-nums", s.t)}>{s.v}</div>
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
                {[42, 58, 45, 70, 62, 78, 55, 82, 68, 74, 60, 88, 72, 64].map((h, i) => (
                  <div key={i} className="flex-1 rounded-sm bg-emerald-600/80" style={{ height: `${h}%`, opacity: 0.35 + (i % 3) * 0.22 }} />
                ))}
              </div>
            </div>
            <div className="space-y-2 rounded-lg border border-stone-100 p-3 lg:col-span-2">
              <div className="h-2 w-20 rounded bg-stone-300" />
              {[1, 2, 3].map((i) => (
                <div key={i} className="flex items-center gap-2.5 rounded-md border border-stone-50 p-2">
                  <span className="h-7 w-7 shrink-0 rounded-full" style={{ background: ["#047857", "#0f766e", "#57534e"][i - 1] + "1a", border: `1px solid ${["#047857", "#0f766e", "#57534e"][i - 1]}40` }} />
                  <div className="flex-1">
                    <div className="h-1.5 w-20 rounded bg-stone-300" />
                    <div className="mt-1 h-1.5 w-14 rounded bg-stone-100" />
                  </div>
                  <div className="h-4 w-12 rounded-full bg-stone-200" />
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
  // Deep-audit a11y: honor prefers-reduced-motion by dropping entrance animations
  const prefersReducedMotion = useReducedMotion()
  const fade = prefersReducedMotion ? {} : fadeUp

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8)
    window.addEventListener("scroll", onScroll, { passive: true })
    return () => window.removeEventListener("scroll", onScroll)
  }, [])

  const go = (id: string) => {
    setMenuOpen(false)
    document.getElementById(id)?.scrollIntoView({ behavior: prefersReducedMotion ? "auto" : "smooth" })
  }

  return (
    <div className="flex min-h-screen flex-col bg-white text-stone-900">
      {/* navbar */}
      <header className={cn("sticky top-0 z-40 border-b transition-colors", scrolled ? "border-stone-200 bg-white/90 backdrop-blur" : "border-transparent bg-white")}>
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <WorkZenLogo onClick={() => navigate("/")} />
          <nav aria-label="Main" className="hidden items-center gap-1 md:flex">
            {NAV_SECTIONS.map((s) => (
              <button type="button" key={s.id} onClick={() => go(s.id)} className="rounded-md px-3 py-2 text-sm text-stone-600 transition-colors hover:bg-stone-100 hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
                {s.label}
              </button>
            ))}
          </nav>
          <div className="hidden items-center gap-2 md:flex">
            {session?.authenticated ? (
              <Button size="sm" onClick={() => navigate(session.surface === "platform" ? hostUrl(ADMIN_HOST) : hostUrl(tenantHost(session.tenant?.slug || "")))} className="bg-emerald-700 hover:bg-emerald-800">
                Open workspace <ChevronRight className="ml-1 h-4 w-4" />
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
              <button type="button" key={s.id} onClick={() => go(s.id)} className="block w-full rounded-md px-3 py-2.5 text-left text-sm text-stone-700 hover:bg-stone-100">{s.label}</button>
            ))}
            <div className="mt-2 flex gap-2 border-t border-stone-100 pt-3">
              {session?.authenticated ? (
                <Button size="sm" className="flex-1 bg-emerald-700 hover:bg-emerald-800" onClick={() => { setMenuOpen(false); navigate(session.surface === "platform" ? hostUrl(ADMIN_HOST) : hostUrl(tenantHost(session.tenant?.slug || ""))) }}>
                  Open workspace <ChevronRight className="ml-1 h-4 w-4" />
                </Button>
              ) : (
                <>
                  <Button variant="outline" size="sm" className="flex-1" onClick={() => { setMenuOpen(false); navigate(hostUrl(WWW_HOST, "/login")) }}>Log in</Button>
                  <Button size="sm" className="flex-1 bg-emerald-700 hover:bg-emerald-800" onClick={() => { setMenuOpen(false); navigate(hostUrl(WWW_HOST, "/signup")) }}>Start free trial</Button>
                </>
              )}
            </div>
          </div>
        )}
      </header>

      <main>
        {/* hero */}
        <section id="top" className="relative">
          <div className="mx-auto max-w-6xl px-4 pb-16 pt-20 sm:px-6 sm:pt-28">
            <motion.div {...fade} className="mx-auto max-w-3xl text-center">
              <span className="inline-flex items-center gap-2 rounded-full border border-stone-200 bg-stone-50 px-3 py-1 text-xs font-medium text-stone-600">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" />
                Multi-tenant HRMS · organization-isolated workspaces
              </span>
              <h1 className="mt-6 text-balance text-4xl font-semibold leading-[1.1] tracking-tight text-stone-900 sm:text-6xl">
                HR operations that run themselves —{" "}
                <span className="text-emerald-700">down to the payslip</span>
              </h1>
              <p className="mx-auto mt-5 max-w-2xl text-pretty text-base leading-relaxed text-stone-600 sm:text-lg">
                WorkZenHR gives every organization its own secure workspace for employees, attendance,
                leave, Indian payroll, recruitment and performance — with self-service your team actually enjoys using.
              </p>
              <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
                <Button size="lg" onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="h-11 bg-emerald-700 px-6 text-[15px] hover:bg-emerald-800">
                  Get started free <ArrowRight className="ml-2 h-4 w-4" />
                </Button>
                <Button size="lg" variant="outline" onClick={() => go("product")} className="h-11 border-stone-300 px-6 text-[15px] text-stone-700 hover:bg-stone-50">
                  See the product
                </Button>
              </div>
              <p className="mt-4 text-xs text-stone-500">Free Starter plan · No credit card · Provisioned in under a minute</p>
            </motion.div>
            <motion.div {...fade} className="mx-auto mt-14 max-w-5xl">
              <DashboardMock />
            </motion.div>
          </div>
        </section>

        {/* trusted by */}
        <section className="border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
            <motion.p {...fade} className="text-center text-xs font-medium uppercase tracking-wider text-stone-500">
              Workspaces running on WorkZenHR
            </motion.p>
            <motion.div {...fade} className="mt-5 flex flex-wrap items-center justify-center gap-x-10 gap-y-4">
              {["Acme Industries", "Technova Labs", "Northwind Trading"].map((name) => (
                <span key={name} className="text-[15px] font-semibold tracking-tight text-stone-500">{name}</span>
              ))}
              <span className="text-[13px] font-medium text-stone-500">+ your organization</span>
            </motion.div>
            <motion.p {...fade} className="mt-3 text-center text-[11px] text-stone-500">
              Demo workspaces included in this deployment — sign up to add yours.
            </motion.p>
          </div>
        </section>

        {/* features */}
        <section id="features" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-20 sm:px-6">
          <motion.div {...fade} className="max-w-2xl">
            <p className="text-sm font-semibold text-emerald-700">Features</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Every module your HR team runs on, one system</h2>
            <p className="mt-3 text-stone-600">From the first offer letter to every month-end payroll — with permissions that keep sensitive data exactly where it belongs.</p>
          </motion.div>
          <div className="mt-12 grid grid-cols-1 gap-x-8 gap-y-10 sm:grid-cols-2 lg:grid-cols-4">
            {FEATURES.map((f, i) => (
              <motion.div key={f.title} {...fade} transition={{ ...fade.transition, delay: (i % 4) * 0.06 }}>
                <div className="flex h-10 w-10 items-center justify-center rounded-lg border border-stone-200 bg-white text-emerald-700 shadow-sm">
                  <f.icon className="h-5 w-5" />
                </div>
                <h3 className="mt-4 text-[15px] font-semibold">{f.title}</h3>
                <p className="mt-1.5 text-sm leading-relaxed text-stone-600">{f.desc}</p>
              </motion.div>
            ))}
          </div>
        </section>

        {/* product preview */}
        <section id="product" className="scroll-mt-20 border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <div className="grid items-center gap-12 lg:grid-cols-2">
              <motion.div {...fade}>
                <p className="text-sm font-semibold text-emerald-700">Product</p>
                <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Designed for HR teams, loved by employees</h2>
                <p className="mt-4 text-stone-600">A calm, focused interface over serious machinery: tenant-isolated data, versioned payroll rules, granular role permissions and complete audit trails on every mutation.</p>
                <ul className="mt-6 space-y-3">
                  {[
                    "Workspace-per-organization with server-side tenant resolution",
                    "Role-based access across 8 default roles and every module",
                    "Attendance engine extensible to biometric and GPS sources",
                    "Payslips published straight to employee self-service",
                    "Audit logs for platform and workspace actions",
                  ].map((item) => (
                    <li key={item} className="flex items-start gap-3 text-sm text-stone-700">
                      <span className="mt-0.5 flex h-5 w-5 items-center justify-center rounded-full bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                        <Check className="h-3 w-3" />
                      </span>
                      {item}
                    </li>
                  ))}
                </ul>
              </motion.div>
              <motion.div {...fade} className="space-y-4">
                {[
                  { icon: Clock, t: "Daily attendance sheet", d: "One screen to mark, review and correct the whole organization's day." },
                  { icon: FileText, t: "Payslip generation", d: "Compute, approve and publish — employees download from self-service instantly." },
                  { icon: Bell, t: "Notification center", d: "Approvals, expiring documents and payroll events reach the right people." },
                ].map((item) => (
                  <div key={item.t} className="rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                    <div className="flex items-center gap-3">
                      <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700"><item.icon className="h-5 w-5" /></span>
                      <div>
                        <p className="text-sm font-semibold">{item.t}</p>
                        <p className="text-sm text-stone-600">{item.d}</p>
                      </div>
                    </div>
                  </div>
                ))}
                <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-5">
                  <div className="flex items-center gap-3">
                    <ShieldCheck className="h-5 w-5 text-emerald-700" />
                    <p className="text-sm font-medium text-emerald-900">Cross-tenant isolation is enforced server-side and verified — one workspace can never read another&apos;s data.</p>
                  </div>
                </div>
              </motion.div>
            </div>
          </div>
        </section>

        {/* how it works */}
        <section id="how" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-20 sm:px-6">
          <motion.div {...fade} className="max-w-2xl">
            <p className="text-sm font-semibold text-emerald-700">How it works</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">From signup to salary day, without the busywork</h2>
            <p className="mt-3 text-stone-600">Three steps and you are live — every step below maps to a real, working flow in this deployment.</p>
          </motion.div>
          <div className="relative mt-12 grid gap-10 md:grid-cols-3 md:gap-8">
            <div aria-hidden="true" className="absolute inset-x-0 top-5 hidden border-t border-dashed border-stone-200 md:block" />
            {STEPS.map((s, i) => (
              <motion.div key={s.title} {...fade} transition={{ ...fade.transition, delay: i * 0.08 }} className="relative">
                <span className="flex h-10 w-10 items-center justify-center rounded-full border border-emerald-200 bg-emerald-50 text-sm font-semibold tabular-nums text-emerald-800 ring-8 ring-white">
                  {String(i + 1).padStart(2, "0")}
                </span>
                <h3 className="mt-4 text-[15px] font-semibold">{s.title}</h3>
                <p className="mt-1.5 text-sm leading-relaxed text-stone-600">{s.desc}</p>
              </motion.div>
            ))}
          </div>
        </section>

        {/* benefits */}
        <section className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <motion.div {...fade} className="max-w-2xl">
            <p className="text-sm font-semibold text-emerald-700">Why WorkZenHR</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Built like infrastructure, not like a spreadsheet</h2>
          </motion.div>
          <div className="mt-12 grid gap-8 sm:grid-cols-2">
            {BENEFITS.map((b) => (
              <motion.div key={b.title} {...fade} className="flex gap-4">
                <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-stone-100 text-stone-700">
                  <b.icon className="h-5 w-5" />
                </span>
                <div>
                  <h3 className="text-[15px] font-semibold">{b.title}</h3>
                  <p className="mt-1 text-sm leading-relaxed text-stone-600">{b.desc}</p>
                </div>
              </motion.div>
            ))}
          </div>
        </section>

        {/* solutions */}
        <section id="solutions" className="scroll-mt-20 border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <motion.div {...fade} className="max-w-2xl">
              <p className="text-sm font-semibold text-emerald-700">Solutions</p>
              <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Tuned for how your industry actually works</h2>
            </motion.div>
            <div className="mt-12 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
              {SOLUTIONS.map((s) => (
                <motion.div key={s.title} {...fade} className="rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                  <s.icon className="h-5 w-5 text-emerald-700" />
                  <h3 className="mt-3 text-[15px] font-semibold">{s.title}</h3>
                  <p className="mt-1.5 text-sm leading-relaxed text-stone-600">{s.desc}</p>
                </motion.div>
              ))}
            </div>
          </div>
        </section>

        {/* india compliance */}
        <section id="compliance" className="mx-auto max-w-6xl scroll-mt-20 px-4 py-20 sm:px-6">
          <motion.div {...fade} className="max-w-2xl">
            <p className="text-sm font-semibold text-emerald-700">India compliance</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Statutory payroll that keeps up with the law</h2>
            <p className="mt-3 text-stone-600">
              EPF, ESIC, Professional Tax and TDS are <strong className="font-medium text-stone-800">versioned, effective-dated configuration</strong> — not
              hardcoded rates. When a notification changes a slab, you update the rule the same day; every run is computed from the active version and printed
              line-by-line on the payslip.
            </p>
          </motion.div>
          <div className="mt-12 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {STATUTORY.map((s) => (
              <motion.div key={s.code} {...fade} className="flex flex-col rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                <div className="flex items-center justify-between">
                  <span className="rounded-md bg-emerald-50 px-2 py-1 text-[11px] font-semibold tracking-wide text-emerald-800 ring-1 ring-emerald-600/20">{s.code}</span>
                  <span className="text-[11px] font-medium text-stone-400">versioned rule</span>
                </div>
                <h3 className="mt-3 min-h-[40px] text-[15px] font-semibold leading-snug">{s.name}</h3>
                <ul className="mt-3 space-y-1.5">
                  {s.lines.map((l) => (
                    <li key={l} className="flex items-start gap-2 text-[13px] text-stone-700">
                      <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-600" />
                      {l}
                    </li>
                  ))}
                </ul>
                <p className="mt-3 border-t border-stone-100 pt-3 text-xs leading-relaxed text-stone-500">{s.note}</p>
              </motion.div>
            ))}
          </div>
          <motion.div {...fade} className="mt-6 flex flex-col gap-3 rounded-xl border border-emerald-200 bg-emerald-50/60 p-5 sm:flex-row sm:items-center sm:justify-between">
            <p className="text-sm text-emerald-900">
              Every payslip carries the full statutory breakup — employee and employer EPF, ESIC, PT and TDS — and every rule change is audit-logged with who changed it and when.
            </p>
            <span className="shrink-0 rounded-full bg-white px-3 py-1 text-xs font-medium text-emerald-800 ring-1 ring-emerald-600/20">GST-exclusive pricing · compliant invoicing</span>
          </motion.div>
          <motion.p {...fade} className="mt-4 text-xs leading-relaxed text-stone-500">
            Compliance note: default slabs ship with FY 2025-26 values. Payroll requires a compliance review before production go-live — slabs change every fiscal year and PT varies by state.
          </motion.p>
        </section>

        {/* integrations */}
        <section className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <motion.div {...fade} className="max-w-2xl">
            <p className="text-sm font-semibold text-emerald-700">Integrations</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Connects with your stack</h2>
          </motion.div>
          <div className="mt-12 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {INTEGRATIONS.map((it) => (
              <motion.div key={it.name} {...fade} className="flex items-start justify-between gap-3 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                <div>
                  <p className="text-sm font-semibold">{it.name}</p>
                  <p className="mt-1 text-sm text-stone-600">{it.desc}</p>
                </div>
                <span className="shrink-0 rounded-full bg-stone-100 px-2.5 py-0.5 text-[11px] font-medium text-stone-500">{it.tag}</span>
              </motion.div>
            ))}
          </div>
        </section>

        {/* pricing */}
        <section id="pricing" className="scroll-mt-20 border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <motion.div {...fade} className="mx-auto max-w-2xl text-center">
              <p className="text-sm font-semibold text-emerald-700">Pricing</p>
              <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Simple plans that grow with your team</h2>
              <p className="mt-3 text-stone-600">Start free. Upgrade when you need payroll, recruitment and analytics. Annual billing gives you two months free.</p>
            </motion.div>
            <div className="mt-12 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
              {PLANS.map((p) => (
                <motion.div
                  key={p.code}
                  {...fade}
                  className={cn(
                    "relative flex flex-col rounded-xl border bg-white p-6 shadow-sm",
                    p.popular ? "border-emerald-600 ring-1 ring-emerald-600" : "border-stone-200",
                  )}
                >
                  {p.popular && (
                    <span className="absolute -top-2.5 left-1/2 -translate-x-1/2 rounded-full bg-emerald-700 px-2.5 py-0.5 text-[11px] font-medium text-white">Most popular</span>
                  )}
                  <h3 className="text-sm font-semibold text-stone-900">{p.name}</h3>
                  <div className="mt-3 flex items-baseline gap-1">
                    <span className="text-3xl font-semibold tracking-tight">{p.price === 0 ? "Free" : `₹${p.price}`}</span>
                    {p.price > 0 && <span className="text-xs text-stone-500">/employee/mo</span>}
                  </div>
                  <p className="mt-1 text-xs text-stone-500">{p.max}</p>
                  <p className="mt-3 text-sm leading-relaxed text-stone-600">{p.desc}</p>
                  <ul className="mt-5 flex-1 space-y-2.5">
                    {p.features.map((f) => (
                      <li key={f} className="flex items-start gap-2.5 text-[13px] text-stone-700">
                        <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-600" />
                        {f}
                      </li>
                    ))}
                  </ul>
                  <Button
                    className={cn("mt-6 w-full", p.popular ? "bg-emerald-700 hover:bg-emerald-800" : "border-stone-300 bg-white text-stone-800 hover:bg-stone-50")}
                    variant={p.popular ? "default" : "outline"}
                    onClick={() => navigate(hostUrl(WWW_HOST, `/signup?plan=${p.code}`))}
                  >
                    {p.cta}
                  </Button>
                </motion.div>
              ))}
            </div>
            <motion.p {...fade} className="mt-6 text-center text-xs text-stone-500">
              Prices in INR, exclusive of GST. Enterprise supports custom domains and SSO.
            </motion.p>
          </div>
        </section>

        {/* FAQ */}
        <section id="faq" className="mx-auto max-w-3xl scroll-mt-20 px-4 py-20 sm:px-6">
          <motion.div {...fade} className="text-center">
            <p className="text-sm font-semibold text-emerald-700">FAQ</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Questions, answered</h2>
          </motion.div>
          <motion.div {...fade} className="mt-10">
            <Accordion type="single" collapsible className="w-full">
              {FAQS.map((f, i) => (
                <AccordionItem key={i} value={`q-${i}`}>
                  <AccordionTrigger className="text-left text-[15px] font-medium hover:no-underline">{f.q}</AccordionTrigger>
                  <AccordionContent className="text-sm leading-relaxed text-stone-600">{f.a}</AccordionContent>
                </AccordionItem>
              ))}
            </Accordion>
          </motion.div>
        </section>

        {/* final CTA */}
        <section className="border-t border-stone-100 bg-stone-900">
          <div className="mx-auto max-w-6xl px-4 py-20 text-center sm:px-6">
            <motion.h2 {...fade} className="mx-auto max-w-2xl text-balance text-3xl font-semibold tracking-tight text-white sm:text-4xl">
              Your HR, organized by tomorrow morning
            </motion.h2>
            <motion.p {...fade} className="mx-auto mt-4 max-w-xl text-stone-300">
              Create your organization, pick your workspace address and invite your team. WorkZenHR handles the rest.
            </motion.p>
            <motion.div {...fade} className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Button size="lg" onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="h-11 bg-emerald-600 px-6 text-[15px] hover:bg-emerald-500">
                Create your workspace <ArrowRight className="ml-2 h-4 w-4" />
              </Button>
              <Button size="lg" variant="outline" onClick={() => navigate(hostUrl(WWW_HOST, "/login"))} className="h-11 border-stone-500 bg-transparent px-6 text-[15px] text-stone-200 hover:bg-stone-800 hover:text-white">
                Log in to an existing workspace
              </Button>
            </motion.div>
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
                    <t.icon className="h-3.5 w-3.5 shrink-0 text-stone-400" aria-hidden="true" />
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
                onClick={() => window.scrollTo({ top: 0, behavior: prefersReducedMotion ? "auto" : "smooth" })}
                className="inline-flex items-center gap-1 rounded-sm transition-colors hover:text-stone-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
              >
                <ArrowUp className="h-3.5 w-3.5" aria-hidden="true" /> Back to top
              </button>
            </div>
          </div>
        </div>
      </footer>
    </div>
  )
}
