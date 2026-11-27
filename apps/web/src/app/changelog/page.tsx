import Link from "next/link"
import type { Metadata } from "next"
import { WorkZenLogo } from "@/components/hrms/logo"

export const metadata: Metadata = {
  title: "Changelog",
  description: "What shipped in WorkZenHR, and when.",
  alternates: { canonical: "/changelog" },
}

const ENTRIES = [
  {
    date: "25 Nov 2026",
    title: "Public launch",
    body: "WorkZenHR is live. Employee records, attendance, leave, Indian payroll (EPF, ESIC, PT, TDS, gratuity, LWF), recruitment and performance — with tenant isolation, RBAC and versioned statutory rules.",
  },
]

export default function ChangelogPage() {
  return (
    <div className="min-h-screen bg-white text-stone-900">
      <header className="border-b border-stone-200">
        <div className="mx-auto flex h-16 max-w-3xl items-center justify-between px-4">
          <Link href="/" aria-label="WorkZenHR home"><WorkZenLogo /></Link>
          <Link href="/" className="text-sm font-medium text-emerald-700 hover:underline">← Back to site</Link>
        </div>
      </header>
      <main className="mx-auto max-w-3xl px-4 py-12">
        <p className="text-xs font-semibold uppercase tracking-wider text-emerald-800">Changelog</p>
        <h1 className="mt-3 text-3xl font-semibold tracking-tight sm:text-4xl">What shipped, and when</h1>
        <p className="mt-4 text-base leading-relaxed text-stone-600">
          We ship weekly. Each entry below is a real change to the product.
        </p>
        <div className="mt-10 space-y-8">
          {ENTRIES.map((e) => (
            <article key={e.date} className="border-t border-stone-200 pt-6">
              <p className="text-xs font-medium text-stone-500">{e.date}</p>
              <h2 className="mt-1 text-lg font-semibold text-stone-900">{e.title}</h2>
              <p className="mt-2 text-sm leading-relaxed text-stone-600">{e.body}</p>
            </article>
          ))}
        </div>
      </main>
      <footer className="border-t border-stone-100 py-6 text-center text-xs text-stone-500">
        © {new Date().getFullYear()} WorkZenHR · <Link href="/security" className="hover:text-stone-600">Security</Link> · <Link href="/privacy" className="hover:text-stone-600">Privacy</Link>
      </footer>
    </div>
  )
}