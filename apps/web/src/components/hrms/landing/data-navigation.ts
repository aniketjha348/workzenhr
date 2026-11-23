import type { LucideIcon } from "lucide-react"
import { Briefcase, Factory, HeartPulse, Rocket, ShoppingBag } from "lucide-react"

export const NAV_LINKS = [
  { label: "Features", target: "features", path: "/features", title: "Every module your people team needs" },
  { label: "Product", target: "product", path: "/product", title: "A command center for your entire organization" },
  { label: "Compliance", target: "compliance", path: "/compliance", title: "Indian statutory payroll, versioned like source code" },
  { label: "Industries", target: "industries", path: "/industries", title: "Solutions for technology, manufacturing, retail and services" },
  { label: "Integrations", target: "integrations", path: "/integrations", title: "Mobile punches, Razorpay, REST API and CSV" },
  { label: "Pricing", target: "pricing", path: "/pricing", title: "Pay per module, per employee" },
  { label: "FAQ", target: "faq", path: "/faq", title: "Frequently asked questions" },
] as const

export const TRUST_MARKERS = ["No credit card", "Setup in minutes", "Tenant-isolated data"] as const

export const STATS = [
  { value: "20+", label: "HR modules, one login" },
  { value: "100%", label: "EPF · ESI · TDS · PT compliance" },
  { value: "6", label: "Statutory rule groups" },
  { value: "<2s", label: "Payroll preview, full company" },
]

export const SEGMENTS: { label: string; icon: LucideIcon }[] = [
  { label: "IT services", icon: Briefcase },
  { label: "Manufacturing", icon: Factory },
  { label: "Retail & E-comm", icon: ShoppingBag },
  { label: "Healthcare", icon: HeartPulse },
  { label: "Startups & Scaleups", icon: Rocket },
]
