import {
  FileSpreadsheet,
  Fingerprint,
  Terminal,
  Webhook,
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

// ---------------- Integrations ----------------
export const INTEGRATIONS = [
  { name: "Mobile attendance", note: "Location-tagged check-ins from iOS and Android", icon: Fingerprint },
  { name: "Razorpay billing", note: "Automated GST invoices and subscription payments", icon: Webhook },
  { name: "API endpoints", note: "Connect internal tools through the app's /api/v1 endpoints", icon: Terminal },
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
