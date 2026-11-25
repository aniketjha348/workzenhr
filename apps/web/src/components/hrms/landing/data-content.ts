import {
  Briefcase,
  Cpu,
  Factory,
  FileSpreadsheet,
  Fingerprint,
  Network,
  Scale,
  ShieldCheck,
  ShoppingBag,
  Terminal,
  Webhook,
  Zap,
} from "lucide-react"

export const ATTENDANCE_ROWS = [
  {
    initials: "AS",
    tint: "bg-emerald-100 text-emerald-800",
    name: "Aarav Shah",
    team: "Engineering",
    meta: "Checked in 9:02",
    status: "On time",
    statusBadge: "border-emerald-200 bg-emerald-50 text-emerald-700",
  },
  {
    initials: "NK",
    tint: "bg-emerald-100 text-emerald-800",
    name: "Neha Kulkarni",
    team: "Product & Design",
    meta: "Checked in 10:14",
    status: "Late",
    statusBadge: "border-amber-200 bg-amber-50 text-amber-700",
  },
  {
    initials: "RD",
    tint: "bg-amber-100 text-amber-800",
    name: "Rohan Das",
    team: "Sales Operations",
    meta: "Approved on 12 Jan",
    status: "On leave",
    statusBadge: "border-stone-200 bg-stone-100 text-stone-600",
  },
]

// ---------------- Benefits (Why WorkZen) ----------------
export const BENEFITS = [
  {
    icon: Network,
    title: "Multi-tenant by design",
    lines: [
      "Every organization gets an isolated workspace at its own subdomain — separate data, separate user directory, separate access control.",
      "Permissions are verified on every request, not just at login. One company's admins can never query another's data.",
    ],
  },
  {
    icon: Scale,
    title: "Compliance-ready Indian payroll",
    lines: [
      "PF, ESI, professional tax, TDS, gratuity and LWF are modeled as configurable, versioned rule sets — never hard-coded formulas.",
      "Each payslip traces back to the exact rule version that generated it, so reviews stay auditable.",
    ],
  },
  {
    icon: ShieldCheck,
    title: "Secure by default",
    lines: [
      "OTP sign-in, tenant-isolated sessions and role-based access protect every account — enforced platform-wide, not gated by tier.",
      "Audit logs give traceability of who changed what, and when.",
    ],
  },
  {
    icon: Zap,
    title: "Built for daily HR operations",
    lines: [
      "One coherent, responsive design system across core HR, attendance, leave, payroll, recruitment and performance.",
      "Identical workflows on desktop and mobile, so critical approvals never have to wait for a laptop.",
    ],
  },
]

// ---------------- Industries ----------------
export const INDUSTRIES = [
  {
    key: "technology",
    label: "Technology",
    icon: Cpu,
    headline: "For teams that ship weekly",
    desc: "Engineering orgs blend full-timers, interns and contractors — and change structure rapidly.",
    bullets: [
      "Track contractors, consultants and interns alongside permanent headcount",
      "Automate probation reviews and confirmation workflows",
    ],
  },
  {
    key: "manufacturing",
    label: "Manufacturing",
    icon: Factory,
    headline: "For plants that never pause",
    desc: "Shift-based operations need attendance and compliance that survives the shop floor.",
    bullets: [
      "Shift timings, grace periods and overtime tracking",
      "EPF, ESI and state professional tax rules configured per branch and state",
    ],
  },
  {
    key: "retail",
    label: "Retail & E-commerce",
    icon: ShoppingBag,
    headline: "For seasons that spike",
    desc: "Hiring surges across store branches and fulfilment centres, then settles.",
    bullets: [
      "Bulk hiring pipelines that move hundreds of candidates simultaneously",
      "Manager-scoped attendance views and leave approvals",
    ],
  },
  {
    key: "services",
    label: "Professional Services",
    icon: Briefcase,
    headline: "For client-facing teams",
    desc: "Consultancies where staffing, billable utilization and leaves intersect.",
    bullets: [
      "Department and designation-based org structure for client teams",
      "Designation hierarchies mapping to every consultant grade",
    ],
  },
]

// ---------------- Integrations ----------------
export const INTEGRATIONS = [
  { name: "Mobile attendance", note: "Location-tagged check-ins from iOS and Android", icon: Fingerprint },
  { name: "Razorpay billing", note: "Automated GST invoices and subscription payments", icon: Webhook },
  { name: "REST API", note: "Connect accounting or internal tools via /api/v1", icon: Terminal },
  { name: "CSV import & export", note: "Bulk upload rosters and export payroll sheets", icon: FileSpreadsheet },
]

// ---------------- Pricing Plans ----------------
// Derived from src/lib/plans.ts — the same source the database seed and the
// runtime module gating use, so marketing copy can never drift from reality.
import { PLANS, MODULES } from "@/lib/plans"

export const PRICING_PLANS = PLANS.map((p) => ({
  key: p.code,
  name: p.name,
  description: p.description,
  monthly: p.priceMonthly,
  annual: p.priceAnnual / 12, // per-employee/month equivalent when billed annually
  maxEmployees: p.maxEmployees > 0 ? `Up to ${p.maxEmployees} employees` : "Unlimited employees",
  features: p.features,
  popular: Boolean(p.popular),
  cta: p.cta,
}))

/** Paid modules with their per-employee price — plans are bundles of these. */
export const PRICING_MODULES = MODULES.filter((m) => m.priceMonthly > 0)
