import Link from "next/link"
import { ArrowUp, LockKeyhole, Mail, Scale, ShieldCheck } from "lucide-react"
import { WorkZenLogo } from "@/components/hrms/logo"
import { NAV_LINKS } from "./data-navigation"

export function SiteFooter() {
  return (
    <footer className="mt-auto border-t border-stone-200">
      {/* ── Main footer grid ──────────────────────────────────────── */}
      <div className="bg-white">
        <div className="mx-auto max-w-6xl px-4 py-12 sm:px-6">
          <div className="grid gap-10 sm:grid-cols-2 lg:grid-cols-5">
            {/* Brand column */}
            <div className="lg:col-span-2">
              <Link
                href="/"
                aria-label="WorkZen HR home"
                className="inline-flex rounded-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
              >
                <WorkZenLogo />
              </Link>
              <p className="mt-3.5 max-w-xs text-sm leading-relaxed text-stone-600">
                HR and payroll software for Indian companies — employee records, attendance, leave,
                payroll, and performance with EPF, ESIC, PT and TDS built in.
              </p>
              <a
                href="mailto:support@workzenhr.in"
                className="mt-4 inline-flex items-center gap-2 text-xs font-medium text-stone-700 hover:text-emerald-800"
              >
                <Mail className="h-3.5 w-3.5 text-stone-400" />
                support@workzenhr.in
              </a>
              <p className="mt-1.5 text-xs text-stone-500">
                Bengaluru, India · Mon–Sat, 9 AM – 7 PM IST
              </p>
            </div>

            {/* Product Links */}
            <div>
              <p className="text-xs font-semibold text-stone-900">Product</p>
              <ul className="mt-3 space-y-2 text-sm text-stone-600">
                {NAV_LINKS.map((link) => (
                  <li key={link.label}>
                    <Link
                      href={link.path}
                      onClick={(e) => {
                        e.preventDefault()
                        const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches
                        document.getElementById(link.target)?.scrollIntoView({
                          behavior: reduceMotion ? "auto" : "smooth",
                          block: "start",
                        })
                      }}
                      className="rounded-sm hover:text-emerald-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
                    >
                      {link.label}
                    </Link>
                  </li>
                ))}
              </ul>
            </div>

            {/* Get Started Links */}
            <div>
              <p className="text-xs font-semibold text-stone-900">Get started</p>
              <ul className="mt-3 space-y-2 text-sm text-stone-600">
                <li>
                  <Link
                    href="/signup?plan=STARTER"
                    className="rounded-sm hover:text-emerald-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
                  >
                    Create free workspace
                  </Link>
                </li>
                <li>
                  <Link
                    href="/finder"
                    className="rounded-sm hover:text-emerald-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
                  >
                    Sign in
                  </Link>
                </li>
                <li>
                  <Link
                    href="/privacy"
                    className="rounded-sm hover:text-emerald-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
                  >
                    Privacy policy
                  </Link>
                </li>
                <li>
                  <Link
                    href="/terms"
                    className="rounded-sm hover:text-emerald-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
                  >
                    Terms of service
                  </Link>
                </li>
              </ul>
            </div>

            {/* Compliance & Trust */}
            <div>
              <p className="text-xs font-semibold text-stone-900">Trust &amp; security</p>
              <ul className="mt-3 space-y-2.5 text-xs text-stone-600">
                <li className="flex items-center gap-2">
                  <LockKeyhole className="h-3.5 w-3.5 shrink-0 text-emerald-700" />
                  Tenant-isolated data
                </li>
                <li className="flex items-center gap-2">
                  <ShieldCheck className="h-3.5 w-3.5 shrink-0 text-emerald-700" />
                  Role-based access control
                </li>
                <li className="flex items-center gap-2">
                  <Scale className="h-3.5 w-3.5 shrink-0 text-emerald-700" />
                  Indian statutory payroll
                </li>
                <li className="flex items-center gap-2">
                  <ShieldCheck className="h-3.5 w-3.5 shrink-0 text-emerald-700" />
                  DPDP-aware data handling
                </li>
              </ul>
            </div>
          </div>

          {/* Bottom Bar */}
          <div className="mt-10 flex flex-col items-center justify-between gap-3 border-t border-stone-100 pt-6 sm:flex-row">
            <p className="text-xs text-stone-400">
              © {new Date().getFullYear()} WorkZen HR · Built in India
            </p>
            <div className="flex items-center gap-5 text-xs text-stone-400">
              <Link href="/privacy" className="rounded-sm hover:text-stone-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700">
                Privacy
              </Link>
              <Link href="/terms" className="rounded-sm hover:text-stone-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700">
                Terms
              </Link>
              <span>Prices in INR, excl. GST</span>
              <button
                type="button"
                onClick={() => window.scrollTo({
                  top: 0,
                  behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth",
                })}
                className="inline-flex items-center gap-1 rounded-sm transition-colors hover:text-stone-700"
              >
                <ArrowUp className="h-3.5 w-3.5" /> Top
              </button>
            </div>
          </div>
        </div>
      </div>
    </footer>
  )
}
