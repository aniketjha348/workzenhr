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
    screenshot: "/screens/audit-run-detail.png",
    screenshotAlt: "Payroll run detail with employee-wise gross, deductions and net pay",
    screenshotCaption: "Payroll run detail · verify every payslip before approval",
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
    screenshot: "/screens/audit-approve-flow.png",
    screenshotAlt: "WorkZenHR attendance and approval workflow",
    screenshotCaption: "Approval flow · attendance exceptions and manager actions",
  },
  {
    icon: CalendarDays,
    title: "Leave management",
    desc: "Leave policies, balances and manager approval chains — with holiday-aware day counts and clear balance tracking.",
    bullets: ["Balance tracking by leave type", "Manager approval routing", "Holiday-aware leave calculation"],
    screenshot: "/screens/audit-ess-dash.png",
    screenshotAlt: "Employee self-service dashboard with leave and attendance",
    screenshotCaption: "Employee self-service · leave, attendance and updates",
  },
  {
    icon: Smartphone,
    title: "Employee self-service",
    desc: "Mobile-first ESS for employees to apply for leave, punch in, view payslips and company updates — zero tickets to HR.",
    bullets: ["Punch, leave and payslips on mobile", "Company updates in one feed", "No HR ticket for routine requests"],
    screenshot: "/screens/audit-ess-dash-mobile.png",
    screenshotAlt: "WorkZenHR mobile employee self-service dashboard",
    screenshotCaption: "Mobile ESS · the same workflow in the employee's pocket",
  },
  {
    icon: UserPlus,
    title: "Recruitment ATS",
    desc: "Candidate pipelines from requisition to offer, with interviews and a hire-to-employee handoff.",
    bullets: ["Job openings and candidate pipeline", "Interview scheduling", "Hire-to-employee handoff"],
    screenshot: "/screens/audit-platform-overview.png",
    screenshotAlt: "WorkZenHR platform dashboard with organization and hiring overview",
    screenshotCaption: "Recruitment and organization overview · one operating view",
  },
  {
    icon: Target,
    title: "Performance & goals",
    desc: "Goals, review cycles and manager assessments visible directly alongside each team member's history.",
    bullets: ["Goals and review cycles", "Manager and self assessments", "Progress visible in employee profile"],
    screenshot: "/screens/audit-platform-plans.png",
    screenshotAlt: "WorkZenHR plan and module configuration screen",
    screenshotCaption: "Plan configuration · modules map to real access",
  },
  {
    icon: FolderLock,
    title: "Records & documents",
    desc: "One structured digital record per person — offer letters, relieving letters, KYC documents and audit trails as your organization scales.",
    bullets: ["Structured employee records", "Document uploads and metadata", "Audit trail for every change"],
    screenshot: "/screens/audit-ess-payslip-statutory.png",
    screenshotAlt: "Payslip with statutory computation detail",
    screenshotCaption: "Records and payslips · statutory detail stays traceable",
  },
]
