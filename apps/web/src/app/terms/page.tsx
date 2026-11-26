import Link from "next/link"
import type { Metadata } from "next"
import { WorkZenLogo } from "@/components/hrms/logo"

export const metadata: Metadata = {
  title: "Terms of Service",
  description: "Terms governing use of the WorkZenHR platform: subscriptions, billing, acceptable use and liability.",
  alternates: { canonical: "/terms" },
}

const SECTIONS: Array<{ h: string; body: string[] }> = [
  {
    h: "1. The service",
    body: [
      "WorkZenHR provides a hosted HRMS and Indian payroll platform on a subscription basis. Each organization receives an isolated workspace. We grant you a non-exclusive, non-transferable right to use the service for your internal business operations during your subscription term.",
    ],
  },
  {
    h: "2. Plans, billing and taxes",
    body: [
      "Paid plans are priced per active employee per month (or per year at a 10× monthly rate). Charges are computed server-side as plan price × billable employees (ACTIVE, PROBATION and NOTICE statuses). All prices are in INR and exclusive of 18% GST, which is added at checkout.",
      "Payments are processed by Razorpay. Subscriptions renew at the end of each cycle; you may change plans at any time — upgrades apply immediately, and downgrades take effect on the purchased cycle. The free Starter plan is limited to 10 employees.",
    ],
  },
  {
    h: "3. Free plan and paid plans",
    body: [
      "Starter is free forever for up to 10 employees and does not require a payment instrument. Paid plans activate when payment is completed. We may suspend workspaces with lapsed payments after notice.",
    ],
  },
  {
    h: "4. Your data and responsibilities",
    body: [
      "You own the data you upload. You are responsible for having a lawful basis to process employee data (including notice/consent under the DPDP Act, 2023 where required), for the accuracy of salary and attendance inputs, and for verifying payroll outputs before disbursement.",
      "Statutory defaults (EPF, ESI, PT, TDS) ship as versioned configuration reflecting published rates; they are a computational aid, not legal or tax advice. Your payroll team must review compliance before go-live and after each statutory notification.",
    ],
  },
  {
    h: "5. Acceptable use",
    body: [
      "You may not probe or breach tenant isolation, resell the service without agreement, upload unlawful content, or use the platform to harass or discriminate. We may suspend accounts that violate these terms or applicable law.",
    ],
  },
  {
    h: "6. Availability and liability",
    body: [
      "The service is provided on a commercially reasonable-efforts basis; no uptime percentage or service-level guarantee is promised. To the maximum extent permitted by law, our aggregate liability is limited to the fees paid by you in the 3 months preceding the claim. We are not liable for indirect losses, or for payroll decisions made without review.",
    ],
  },
  {
    h: "7. Termination",
    body: [
      "You may cancel at any time; access continues until the end of the paid cycle. On termination you may export your data (CSV) for 30 days, after which it is deleted or anonymized subject to legal retention requirements.",
    ],
  },
  {
    h: "8. Governing law",
    body: [
      "These terms are governed by the laws of India. Courts at Bengaluru, Karnataka have exclusive jurisdiction. Questions: support@workzenhr.in.",
    ],
  },
]

export default function TermsPage() {
  return (
    <div className="min-h-screen bg-white text-stone-900">
      <header className="border-b border-stone-200">
        <div className="mx-auto flex h-16 max-w-3xl items-center justify-between px-4">
          <Link href="/" aria-label="WorkZenHR home"><WorkZenLogo /></Link>
          <Link href="/" className="text-sm font-medium text-emerald-700 hover:underline">← Back to site</Link>
        </div>
      </header>
      <main className="mx-auto max-w-3xl px-4 py-12">
        <h1 className="text-2xl font-bold tracking-tight">Terms of Service</h1>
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
          commercial order forms and tax invoices). Grievance officer: support@workzenhr.in. Questions about these terms:
          support@workzenhr.in.
        </p>
      </section>
      <footer className="border-t border-stone-100 py-6 text-center text-xs text-stone-400">
        © {new Date().getFullYear()} WorkZenHR · <Link href="/privacy" className="hover:text-stone-600">Privacy Policy</Link>
      </footer>
    </div>
  )
}
