import type { LucideIcon } from "lucide-react"
import {
  CalendarDays,
  Clock,
  FileText,
  FolderLock,
  Smartphone,
  Target,
  UserPlus,
  Wallet,
} from "lucide-react"

export type FeatureCard = {
  icon: LucideIcon
  title: string
  desc: string
  screenshot?: string
  screenshotAlt?: string
  screenshotCaption?: string
  bullets: string[]
}

export const LARGE_FEATURES: FeatureCard[] = [
  {
    icon: Wallet,
    title: "Payroll engine",
    desc: "Run a full-cycle payroll in minutes — versioned PF, ESI, PT and TDS rules, itemised payslips, one-click approvals and a clean audit trail behind every single number.",
    screenshot: "/screens/audit-payroll-runs.png",
    screenshotAlt: "WorkZenHR payroll runs list",
    screenshotCaption: "Payroll runs · approve, pay, publish",
    bullets: ["Draft → approve → pay workflow", "LOP proration and mid-month joinings", "Line-by-line payslip verification"],
  },
  {
    icon: FileText,
    title: "Statutory compliance",
    desc: "Versioned statutory rules and audited payroll calculations — every payslip traces back to the exact rule configuration used for that run.",
    screenshot: "/screens/audit-payroll-rules.png",
    screenshotAlt: "Versioned statutory payroll rules",
    screenshotCaption: "Versioned statutory rules · EPF, ESI, PT, TDS",
    bullets: ["Versioned rule sets, never hardcoded rates", "EPF · ESIC · PT · TDS · Gratuity · LWF", "Audit trail back to the exact rule version"],
  },
]

export const MEDIUM_FEATURES: FeatureCard[] = [
  {
    icon: Clock,
    title: "Attendance & check-ins",
    desc: "Web and mobile punches with GPS metadata, shift rules and exception flags — reconciled into one clean timesheet.",
    bullets: ["Web and mobile punch capture", "Late, absent and leave exceptions", "GPS metadata on mobile punches"],
  },
  {
    icon: CalendarDays,
    title: "Leave management",
    desc: "Leave policies, balances and manager approval chains — with holiday-aware day counts and clear balance tracking.",
    bullets: ["Balance tracking by leave type", "Manager approval routing", "Holiday-aware leave calculation"],
  },
  {
    icon: Smartphone,
    title: "Employee self-service",
    desc: "Mobile-first ESS for employees to apply for leave, punch in, view payslips and company updates — zero tickets to HR.",
    bullets: ["Punch, leave and payslips on mobile", "Company updates in one feed", "No HR ticket for routine requests"],
  },
  {
    icon: UserPlus,
    title: "Recruitment ATS",
    desc: "Candidate pipelines from requisition to offer, with interviews and a hire-to-employee handoff.",
    bullets: ["Job openings and candidate pipeline", "Interview scheduling", "Hire-to-employee handoff"],
  },
  {
    icon: Target,
    title: "Performance & goals",
    desc: "Goals, review cycles and manager assessments visible directly alongside each team member's history.",
    bullets: ["Goals and review cycles", "Manager and self assessments", "Progress visible in employee profile"],
  },
  {
    icon: FolderLock,
    title: "Records & documents",
    desc: "One structured digital record per person — offer letters, relieving letters, KYC documents and audit trails as your organization scales.",
    bullets: ["Structured employee records", "Document uploads and metadata", "Audit trail for every change"],
  },
]
