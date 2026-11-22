"use client"
// Marketing website — premium minimalist SaaS design (Linear/Stripe-inspired):
// white canvas, stone neutrals, single emerald accent, restrained motion.
import { motion } from "framer-motion"
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from "@/components/ui/accordion"
import { Button } from "@/components/ui/button"
import {
  Users, CalendarCheck, PlaneTakeoff, Wallet, UserSearch, Target, Smartphone, BarChart3,
  ArrowRight, Check, ShieldCheck, Zap, Globe, Building2, Clock, FileText, Bell, LockKeyhole,
  Menu, X, ChevronRight,
} from "lucide-react"
import { useEffect, useState } from "react"
import { cn } from "@/lib/utils"
import type { Session } from "@/components/hrms/app-root"

const fadeUp = {
  initial: { opacity: 0, y: 14 },
  whileInView: { opacity: 1, y: 0 },
  viewport: { once: true, margin: "-60px" },
  transition: { duration: 0.5, ease: [0.22, 1, 0.36, 1] as const },
}

function Logo({ onClick }: { onClick?: () => void }) {
  return (
    <button onClick={onClick} className="flex items-center gap-2.5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600 rounded-md" aria-label="Meridian HR home">
      <span className="relative flex h-7 w-7 items-center justify-center rounded-[7px] bg-emerald-700 text-white">
        <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden>
          <circle cx="8" cy="8" r="6.4" stroke="currentColor" strokeWidth="1.4" />
          <path d="M8 1.6v12.8M3.2 8h9.6M4.4 3.9c1.7 1 2.6 2.5 2.6 4.1s-.9 3.1-2.6 4.1M11.6 3.9c-1.7 1-2.6 2.5-2.6 4.1s.9 3.1 2.6 4.1" stroke="currentColor" strokeWidth="1.1" strokeLinecap="round" />
        </svg>
      </span>
      <span className="text-[15px] font-semibold tracking-tight text-stone-900">Meridian HR</span>
    </button>
  )
}

const NAV_SECTIONS = [
  { id: "features", label: "Features" },
  { id: "product", label: "Product" },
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
  { icon: Building2, title: "Technology & SaaS", desc: "Fast-moving teams with distributed locations, contractors and probation tracking." },
  { icon: Building2, title: "Manufacturing", desc: "Shifts, attendance discipline and overtime rules with audit trails for corrections." },
  { icon: Building2, title: "Professional services", desc: "Utilization-focused org charts, delegated approvals and client-ready reporting." },
  { icon: Building2, title: "Retail & multi-branch", desc: "Branch-level directories, holiday calendars per state, consolidated headcount reporting." },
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

const FAQS = [
  { q: "How does multi-tenancy work?", a: "Each organization gets an isolated workspace addressed as {slug}.meridianhr.io. Tenant identity is resolved server-side from your authenticated session — never from URLs or client-supplied IDs — and every database record carries a tenant scope with tenant-aware unique constraints." },
  { q: "Is the payroll engine compliant with Indian regulations?", a: "The engine implements EPF, ESIC, professional tax and TDS as versioned, tenant-level configuration rather than hardcoded rates. Default configs ship with current FY values, and the product requires a payroll compliance review before production go-live since slabs change every fiscal year." },
  { q: "Can employees see each other's salary data?", a: "No. Payroll visibility is a separate permission from general HR access. Employees can only view their own payslips through self-service, and roles like managers or recruiters have no payroll access at all." },
  { q: "What happens during provisioning?", a: "Creating an organization provisions the tenant, initializes configuration (leave types, statutory rules, shifts), creates the owner account and sends a verification email — all inside a single database transaction so failures never leave a half-created workspace." },
  { q: "How do invitations work?", a: "Owners and HR admins invite employees by email with a role. Invited users receive a temporary password that must be changed at first login, and sessions are invalidated on suspension or password reset." },
  { q: "Can we export our data?", a: "Yes — the employee directory, attendance and reports export to CSV directly from the UI, and all data lives in a standard relational schema you fully own." },
]

// ---------- hero dashboard mock (pure HTML, no images) ----------
function DashboardMock() {
  return (
    <div className="overflow-hidden rounded-xl border border-stone-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04),0_12px_40px_-12px_rgba(0,0,0,0.12)]">
      <div className="flex items-center gap-1.5 border-b border-stone-100 bg-stone-50/60 px-4 py-2.5">
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="h-2.5 w-2.5 rounded-full bg-stone-200" />
        <span className="ml-3 hidden rounded-md border border-stone-200 bg-white px-2.5 py-1 text-[11px] text-stone-400 sm:block">acme.meridianhr.io</span>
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
              { l: "On leave", v: "2", t: "text-violet-700" },
              { l: "Pending approvals", v: "3", t: "text-amber-700" },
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
                  <span className="h-7 w-7 shrink-0 rounded-full" style={{ background: ["#0d9488", "#b45309", "#7c3aed"][i - 1] + "22", border: `1px solid ${["#0d9488", "#b45309", "#7c3aed"][i - 1]}44` }} />
                  <div className="flex-1">
                    <div className="h-1.5 w-20 rounded bg-stone-300" />
                    <div className="mt-1 h-1.5 w-14 rounded bg-stone-100" />
                  </div>
                  <div className="h-4 w-12 rounded-full bg-amber-100" />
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

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8)
    window.addEventListener("scroll", onScroll, { passive: true })
    return () => window.removeEventListener("scroll", onScroll)
  }, [])

  const go = (id: string) => {
    setMenuOpen(false)
    document.getElementById(id)?.scrollIntoView({ behavior: "smooth" })
  }

  return (
    <div className="min-h-screen bg-white text-stone-900">
      {/* navbar */}
      <header className={cn("sticky top-0 z-40 border-b transition-colors", scrolled ? "border-stone-200 bg-white/90 backdrop-blur" : "border-transparent bg-white")}>
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <Logo onClick={() => navigate("/")} />
          <nav aria-label="Main" className="hidden items-center gap-1 md:flex">
            {NAV_SECTIONS.map((s) => (
              <button key={s.id} onClick={() => go(s.id)} className="rounded-md px-3 py-2 text-sm text-stone-600 transition-colors hover:bg-stone-100 hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
                {s.label}
              </button>
            ))}
          </nav>
          <div className="hidden items-center gap-2 md:flex">
            {session?.authenticated ? (
              <Button size="sm" onClick={() => navigate(session.surface === "platform" ? "/admin" : "/app")} className="bg-emerald-700 hover:bg-emerald-800">
                Open workspace <ChevronRight className="ml-1 h-4 w-4" />
              </Button>
            ) : (
              <>
                <Button variant="ghost" size="sm" onClick={() => navigate("/login")} className="text-stone-700 hover:text-stone-900">Log in</Button>
                <Button size="sm" onClick={() => navigate("/signup")} className="bg-emerald-700 hover:bg-emerald-800">Start free trial</Button>
              </>
            )}
          </div>
          <button className="rounded-md p-2 md:hidden" onClick={() => setMenuOpen((v) => !v)} aria-label={menuOpen ? "Close menu" : "Open menu"} aria-expanded={menuOpen}>
            {menuOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
          </button>
        </div>
        {menuOpen && (
          <div className="border-t border-stone-200 bg-white px-4 py-3 md:hidden">
            {NAV_SECTIONS.map((s) => (
              <button key={s.id} onClick={() => go(s.id)} className="block w-full rounded-md px-3 py-2.5 text-left text-sm text-stone-700 hover:bg-stone-100">{s.label}</button>
            ))}
            <div className="mt-2 flex gap-2 border-t border-stone-100 pt-3">
              <Button variant="outline" size="sm" className="flex-1" onClick={() => { setMenuOpen(false); navigate("/login") }}>Log in</Button>
              <Button size="sm" className="flex-1 bg-emerald-700 hover:bg-emerald-800" onClick={() => { setMenuOpen(false); navigate("/signup") }}>Start free trial</Button>
            </div>
          </div>
        )}
      </header>

      <main>
        {/* hero */}
        <section className="relative">
          <div className="mx-auto max-w-6xl px-4 pb-16 pt-20 sm:px-6 sm:pt-28">
            <motion.div {...fadeUp} className="mx-auto max-w-3xl text-center">
              <span className="inline-flex items-center gap-2 rounded-full border border-stone-200 bg-stone-50 px-3 py-1 text-xs font-medium text-stone-600">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" />
                Multi-tenant HRMS · organization-isolated workspaces
              </span>
              <h1 className="mt-6 text-balance text-4xl font-semibold leading-[1.1] tracking-tight text-stone-900 sm:text-6xl">
                HR operations that run themselves —{" "}
                <span className="text-emerald-700">down to the payslip</span>
              </h1>
              <p className="mx-auto mt-5 max-w-2xl text-pretty text-base leading-relaxed text-stone-600 sm:text-lg">
                Meridian HR gives every organization its own secure workspace for employees, attendance,
                leave, Indian payroll, recruitment and performance — with self-service your team actually enjoys using.
              </p>
              <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
                <Button size="lg" onClick={() => navigate("/signup")} className="h-11 bg-emerald-700 px-6 text-[15px] hover:bg-emerald-800">
                  Get started free <ArrowRight className="ml-2 h-4 w-4" />
                </Button>
                <Button size="lg" variant="outline" onClick={() => go("product")} className="h-11 border-stone-300 px-6 text-[15px] text-stone-700 hover:bg-stone-50">
                  See the product
                </Button>
              </div>
              <p className="mt-4 text-xs text-stone-400">Free Starter plan · No credit card · Provisioned in under a minute</p>
            </motion.div>
            <motion.div {...fadeUp} className="mx-auto mt-14 max-w-5xl">
              <DashboardMock />
            </motion.div>
          </div>
        </section>

        {/* trusted by */}
        <section className="border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
            <motion.p {...fadeUp} className="text-center text-xs font-medium uppercase tracking-wider text-stone-400">
              Workspaces running on Meridian HR
            </motion.p>
            <motion.div {...fadeUp} className="mt-5 flex flex-wrap items-center justify-center gap-x-10 gap-y-4">
              {["Acme Industries", "Technova Labs", "Northwind Trading"].map((name) => (
                <span key={name} className="text-[15px] font-semibold tracking-tight text-stone-400">{name}</span>
              ))}
              <span className="text-[13px] font-medium text-stone-400">+ your organization</span>
            </motion.div>
            <motion.p {...fadeUp} className="mt-3 text-center text-[11px] text-stone-400">
              Demo workspaces included in this deployment — sign up to add yours.
            </motion.p>
          </div>
        </section>

        {/* features */}
        <section id="features" className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <motion.div {...fadeUp} className="max-w-2xl">
            <p className="text-sm font-semibold text-emerald-700">Features</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Every module your HR team runs on, one system</h2>
            <p className="mt-3 text-stone-600">From the first offer letter to every month-end payroll — with permissions that keep sensitive data exactly where it belongs.</p>
          </motion.div>
          <div className="mt-12 grid grid-cols-1 gap-x-8 gap-y-10 sm:grid-cols-2 lg:grid-cols-4">
            {FEATURES.map((f, i) => (
              <motion.div key={f.title} {...fadeUp} transition={{ ...fadeUp.transition, delay: (i % 4) * 0.06 }}>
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
        <section id="product" className="border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <div className="grid items-center gap-12 lg:grid-cols-2">
              <motion.div {...fadeUp}>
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
                      <span className="mt-0.5 flex h-4.5 w-4.5 h-5 w-5 items-center justify-center rounded-full bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                        <Check className="h-3 w-3" />
                      </span>
                      {item}
                    </li>
                  ))}
                </ul>
              </motion.div>
              <motion.div {...fadeUp} className="space-y-4">
                {[
                  { icon: Clock, t: "Daily attendance sheet", d: "One screen to mark, review and correct the whole organization's day." },
                  { icon: FileText, t: "Payslip generation", d: "Compute, approve and publish — employees download from self-service instantly." },
                  { icon: Bell, t: "Notification center", d: "Approvals, expiring documents and payroll events reach the right people." },
                ].map((item) => (
                  <div key={item.t} className="rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                    <div className="flex items-center gap-3">
                      <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700"><item.icon className="h-4.5 w-4.5 h-5 w-5" /></span>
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

        {/* benefits */}
        <section className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <motion.div {...fadeUp} className="max-w-2xl">
            <p className="text-sm font-semibold text-emerald-700">Why Meridian</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Built like infrastructure, not like a spreadsheet</h2>
          </motion.div>
          <div className="mt-12 grid gap-8 sm:grid-cols-2">
            {BENEFITS.map((b) => (
              <motion.div key={b.title} {...fadeUp} className="flex gap-4">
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
        <section id="solutions" className="border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <motion.div {...fadeUp} className="max-w-2xl">
              <p className="text-sm font-semibold text-emerald-700">Solutions</p>
              <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Tuned for how your industry actually works</h2>
            </motion.div>
            <div className="mt-12 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
              {SOLUTIONS.map((s) => (
                <motion.div key={s.title} {...fadeUp} className="rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
                  <s.icon className="h-5 w-5 text-emerald-700" />
                  <h3 className="mt-3 text-[15px] font-semibold">{s.title}</h3>
                  <p className="mt-1.5 text-sm leading-relaxed text-stone-600">{s.desc}</p>
                </motion.div>
              ))}
            </div>
          </div>
        </section>

        {/* integrations */}
        <section className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
          <motion.div {...fadeUp} className="max-w-2xl">
            <p className="text-sm font-semibold text-emerald-700">Integrations</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Connects with your stack</h2>
          </motion.div>
          <div className="mt-12 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {INTEGRATIONS.map((it) => (
              <motion.div key={it.name} {...fadeUp} className="flex items-start justify-between gap-3 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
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
        <section id="pricing" className="border-y border-stone-100 bg-stone-50/60">
          <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
            <motion.div {...fadeUp} className="mx-auto max-w-2xl text-center">
              <p className="text-sm font-semibold text-emerald-700">Pricing</p>
              <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Simple plans that grow with your team</h2>
              <p className="mt-3 text-stone-600">Start free. Upgrade when you need payroll, recruitment and analytics. Annual billing gives you two months free.</p>
            </motion.div>
            <div className="mt-12 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
              {PLANS.map((p) => (
                <motion.div
                  key={p.code}
                  {...fadeUp}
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
                    onClick={() => navigate(`/signup?plan=${p.code}`)}
                  >
                    {p.cta}
                  </Button>
                </motion.div>
              ))}
            </div>
            <motion.p {...fadeUp} className="mt-6 text-center text-xs text-stone-400">
              Prices in INR, exclusive of GST. Enterprise supports custom domains and SSO.
            </motion.p>
          </div>
        </section>

        {/* FAQ */}
        <section id="faq" className="mx-auto max-w-3xl px-4 py-20 sm:px-6">
          <motion.div {...fadeUp} className="text-center">
            <p className="text-sm font-semibold text-emerald-700">FAQ</p>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight sm:text-4xl">Questions, answered</h2>
          </motion.div>
          <motion.div {...fadeUp} className="mt-10">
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
            <motion.h2 {...fadeUp} className="mx-auto max-w-2xl text-balance text-3xl font-semibold tracking-tight text-white sm:text-4xl">
              Your HR, organized by tomorrow morning
            </motion.h2>
            <motion.p {...fadeUp} className="mx-auto mt-4 max-w-xl text-stone-300">
              Create your organization, pick your workspace address and invite your team. Meridian handles the rest.
            </motion.p>
            <motion.div {...fadeUp} className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Button size="lg" onClick={() => navigate("/signup")} className="h-11 bg-emerald-600 px-6 text-[15px] hover:bg-emerald-500">
                Create your workspace <ArrowRight className="ml-2 h-4 w-4" />
              </Button>
              <Button size="lg" variant="outline" onClick={() => navigate("/login")} className="h-11 border-stone-600 bg-transparent px-6 text-[15px] text-stone-200 hover:bg-stone-800 hover:text-white">
                Log in to an existing workspace
              </Button>
            </motion.div>
          </div>
        </section>
      </main>

      {/* footer (sticks to bottom, pushed down naturally on long pages) */}
      <footer className="border-t border-stone-100 bg-white">
        <div className="mx-auto max-w-6xl px-4 py-14 sm:px-6">
          <div className="grid grid-cols-2 gap-8 sm:grid-cols-3 lg:grid-cols-5">
            <div className="col-span-2 lg:col-span-2">
              <Logo onClick={() => navigate("/")} />
              <p className="mt-3 max-w-xs text-sm leading-relaxed text-stone-500">
                The modern multi-tenant HRMS platform. Employees, attendance, leave, payroll, recruitment and performance — isolated per organization.
              </p>
            </div>
            {[
              { h: "Product", links: [["Features", "features"], ["How it works", "product"], ["Pricing", "pricing"], ["FAQ", "faq"]] },
              { h: "Platform", links: [["Log in", "/login"], ["Start free trial", "/signup"], ["Platform administration", "/admin"]] },
              { h: "Resources", links: [["Documentation", "/docs-placeholder"], ["API reference", "/docs-placeholder"], ["Security overview", "/docs-placeholder"], ["Status", "/docs-placeholder"]] },
              { h: "Company", links: [["About", "/about-placeholder"], ["Contact", "/contact-placeholder"], ["Privacy", "/legal-placeholder"], ["Terms", "/legal-placeholder"]] },
            ].map((col) => (
              <div key={col.h}>
                <p className="text-xs font-semibold uppercase tracking-wider text-stone-400">{col.h}</p>
                <ul className="mt-3 space-y-2">
                  {col.links.map(([label, target]) => (
                    <li key={label}>
                      <button
                        onClick={() => (target.startsWith("/") ? navigate(target) : go(target))}
                        className="text-sm text-stone-600 transition-colors hover:text-stone-900"
                      >
                        {label}
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
          <div className="mt-12 flex flex-col items-center justify-between gap-3 border-t border-stone-100 pt-6 sm:flex-row">
            <p className="text-xs text-stone-400">© {new Date().getFullYear()} Meridian HR. A multi-tenant HRMS SaaS platform.</p>
            <div className="flex items-center gap-4 text-xs text-stone-400">
              <span className="inline-flex items-center gap-1.5"><LockKeyhole className="h-3.5 w-3.5" /> Tenant-isolated workspaces</span>
              <span>India · GST-ready invoicing</span>
            </div>
          </div>
        </div>
      </footer>
    </div>
  )
}
