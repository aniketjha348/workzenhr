import Link from "next/link"
import type { Metadata } from "next"
import { WorkZenLogo } from "@/components/hrms/logo"

export const metadata: Metadata = {
  title: "Privacy Policy",
  description: "How WorkZenHR collects, isolates, protects and retains organization and employee data.",
  alternates: { canonical: "/privacy" },
}

const SECTIONS: Array<{ h: string; body: string[] }> = [
  {
    h: "1. Who we are",
    body: [
      "WorkZenHR (\"we\", \"us\") operates a multi-tenant HR and payroll platform for Indian organizations. Each customer organization (\"tenant\") controls its own workspace and the employee data inside it. We process that data on the tenant's instructions, as a data processor under the Digital Personal Data Protection Act, 2023 (DPDP Act).",
    ],
  },
  {
    h: "2. Data we process",
    body: [
      "Account data: name, work email, mobile number, role and authentication records (password hashes or OTP delivery logs).",
      "HR data uploaded by your organization: employee records, attendance punches (which may include location metadata when mobile GPS check-in is enabled), leave requests, salary structures, payslips, documents and performance reviews.",
      "Billing data: subscription plan, seat counts, invoice records and payment references. Card/UPI details are handled by Razorpay and never stored on our servers.",
      "Technical data: IP address, browser/user-agent and session timestamps, used for security, rate limiting and audit logs.",
    ],
  },
  {
    h: "3. Isolation and access",
    body: [
      "Every record is scoped to a tenant. Access is enforced server-side on every request using role-based permissions; one organization's users can never query another's data. Platform administrators can access tenant metadata only for support and billing, and such access is audit-logged.",
    ],
  },
  {
    h: "4. Retention and deletion",
    body: [
      "Data is retained while the workspace is active and for the period required by Indian labour and tax law afterwards (payroll records are typically retained for 8 years). On verified request, a tenant owner may export data (CSV) and request workspace deletion; we then remove or anonymize the data except records we must retain by law.",
    ],
  },
  {
    h: "5. Your rights",
    body: [
      "Employees can access and correct their own data through Employee Self-Service. For erasure, grievance redressal or DPDP Act requests, contact your organization's HR owner first, or write to support@workzenhr.in. We respond within 30 days.",
    ],
  },
  {
    h: "6. Security",
    body: [
      "Sessions use httpOnly cookies bound to the workspace host; passwords are hashed; OTPs are rate-limited and single-use; payments are signature-verified. We use encryption in transit (TLS) and access-controlled infrastructure.",
    ],
  },
  {
    h: "7. Contact",
    body: ["Grievance officer: support@workzenhr.in. Statutory entity and registered office details are provided on commercial order forms and tax invoices. This policy may be updated; material changes are announced in-app."],
  },
]

export default function PrivacyPage() {
  return (
    <div className="min-h-screen bg-white text-stone-900">
      <header className="border-b border-stone-200">
        <div className="mx-auto flex h-16 max-w-3xl items-center justify-between px-4">
          <Link href="/" aria-label="WorkZenHR home"><WorkZenLogo /></Link>
          <Link href="/" className="text-sm font-medium text-emerald-700 hover:underline">← Back to site</Link>
        </div>
      </header>
      <main className="mx-auto max-w-3xl px-4 py-12">
        <h1 className="text-2xl font-bold tracking-tight">Privacy Policy</h1>
        <p className="mt-2 text-sm text-stone-500">Last updated: 23 November 2026</p>
        <div className="mt-8 space-y-8">
          {SECTIONS.map((s) => (
            <section key={s.h}>
              <h2 className="text-base font-semibold">{s.h}</h2>
              {s.body.map((p, i) => (
                <p key={i} className="mt-2 text-sm leading-relaxed text-stone-600">{p}</p>
              ))}
            </section>
          ))}
        </div>
      </main>
      <section className="mx-auto max-w-3xl px-4 pb-12">
        <h2 className="text-base font-semibold">Legal entity &amp; contact</h2>
        <p className="mt-2 text-sm leading-relaxed text-stone-600">
          WorkZenHR is operated by WorkZenHR (corporate entity, CIN/GSTIN, and registered office details are stated on
          commercial order forms and tax invoices). Grievance officer: support@workzenhr.in. DPDP requests: support@workzenhr.in.
        </p>
      </section>
      <footer className="border-t border-stone-100 py-6 text-center text-xs text-stone-400">
        © {new Date().getFullYear()} WorkZenHR · <Link href="/terms" className="hover:text-stone-600">Terms of Service</Link>
      </footer>
    </div>
  )
}
