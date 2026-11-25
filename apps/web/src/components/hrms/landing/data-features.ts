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
    desc: "Run monthly payroll in a few clicks. WorkZenHR calculates PF, ESI, PT, TDS, and LOP proration, then generates itemised payslips.",
    screenshot: "/screens/audit-run-detail.png",
    screenshotAlt: "Payroll run detail with employee-wise gross, deductions and net pay",
    screenshotCaption: "Payroll run detail · verify every payslip before approval",
    bullets: ["Draft, approve, and pay workflow", "LOP proration and mid-month joinings", "Line-by-line payslip verification"],
  },
  {
    icon: FileText,
    title: "Statutory compliance",
    desc: "Every payslip stores the exact tax and statutory rule set used that month, so finance teams can verify any past deduction.",
    screenshot: "/screens/audit-payroll-rules.png",
    screenshotAlt: "Versioned statutory payroll rules",
    screenshotCaption: "Versioned statutory rules · EPF, ESI, PT, TDS",
    bullets: ["Versioned rule sets, never hardcoded rates", "EPF, ESIC, PT, TDS, Gratuity, and LWF", "Audit trail back to the exact rule version"],
  },
]

export const MEDIUM_FEATURES: FeatureCard[] = [
  {
    icon: Clock,
    title: "Attendance & check-ins",
    desc: "Record web and mobile check-ins with shift timings, late flags, and location tags in one daily timesheet.",
    bullets: ["Web and mobile punch capture", "Late, absent and leave exceptions", "GPS metadata on mobile punches"],
  },
  {
    icon: CalendarDays,
    title: "Leave management",
    desc: "Set leave types, track remaining balances, and route requests to reporting managers with your holiday calendar built in.",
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
