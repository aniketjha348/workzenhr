import Link from "next/link"
import type { Metadata } from "next"
import { WorkZenLogo } from "@/components/hrms/logo"
import { Lock, ShieldCheck, Database, KeyRound, FileSpreadsheet, Scale } from "lucide-react"

export const metadata: Metadata = {
  title: "Security",
  description: "How WorkZenHR isolates tenant data, enforces access control, and protects payroll and employee records.",
  alternates: { canonical: "/security" },
}

const PILLARS = [
  {
    icon: Database,
    title: "Tenant isolation",
    body: "Every record carries a tenant scope and is filtered server-side on each request. One organization's users cannot query another's data.",
  },
  {
    icon: KeyRound,
    title: "Role-based access",
    body: "Payroll visibility is a separate permission from general HR access. Employees see only their own payslips; managers and recruiters have no payroll access.",
  },
  {
    icon: Lock,
    title: "Authentication",
    body: "OTP sign-in, tenant-isolated sessions, and rate-limited single-use codes. Passwords are hashed; sessions are bound to the workspace host.",
  },
  {
    icon: ShieldCheck,
    title: "Audit trail",
    body: "Statutory rules are versioned by effective date, and every payroll run locks the rule set it used. Audit logs record who changed what, and when.",
  },
  {
    icon: FileSpreadsheet,
    title: "Data portability",
    body: "Export employees, attendance, reports and payslips as CSV at any time. On termination, data remains exportable for 30 days.",
  },
  {
    icon: Scale,
    title: "Encryption in transit",
    body: "All traffic uses TLS. Payments are handled by Razorpay and never stored on our servers.",
  },
]

export default function SecurityPage() {
  return (
    <div className="min-h-screen bg-white text-stone-900">
      <header className="border-b border-stone-200">
        <div className="mx-auto flex h-16 max-w-3xl items-center justify-between px-4">
          <Link href="/" aria-label="WorkZenHR home"><WorkZenLogo /></Link>
          <Link href="/" className="text-sm font-medium text-emerald-700 hover:underline">← Back to site</Link>
        </div>
      </header>
      <main className="mx-auto max-w-3xl px-4 py-12">
        <p className="text-xs font-semibold uppercase tracking-wider text-emerald-800">Security</p>
        <h1 className="mt-3 text-3xl font-semibold tracking-tight sm:text-4xl">How WorkZenHR protects your data</h1>
        <p className="mt-4 text-base leading-relaxed text-stone-600">
          WorkZenHR is a multi-tenant HR and payroll platform. These are the controls that ship in the product today —
          described as implemented, not as certifications we do not hold.
        </p>
        <div className="mt-10 grid gap-6 sm:grid-cols-2">
          {PILLARS.map((p) => (
            <div key={p.title} className="border-t border-stone-200 pt-5">
              <p.icon className="h-5 w-5 text-emerald-800" aria-hidden="true" />
              <h2 className="mt-3 text-base font-semibold text-stone-900">{p.title}</h2>
              <p className="mt-1.5 text-sm leading-relaxed text-stone-600">{p.body}</p>
            </div>
          ))}
        </div>
        <div className="mt-12 rounded-2xl bg-[#101B16] p-6 text-white sm:p-8">
          <h2 className="text-lg font-semibold">Questions or a security review?</h2>
          <p className="mt-1.5 text-sm text-stone-300">
            We are happy to walk through the architecture, share the data model, or answer a vendor questionnaire.
          </p>
          <a
            href="mailto:support@workzenhr.in"
            className="mt-4 inline-flex h-10 items-center gap-2 rounded-md bg-white px-5 text-sm font-semibold text-[#101B16] transition-colors hover:bg-stone-100"
          >
            Contact security team
          </a>
        </div>
      </main>
      <footer className="border-t border-stone-100 py-6 text-center text-xs text-stone-400">
        © {new Date().getFullYear()} WorkZenHR · <Link href="/privacy" className="hover:text-stone-600">Privacy Policy</Link> · <Link href="/terms" className="hover:text-stone-600">Terms</Link>
      </footer>
    </div>
  )
}