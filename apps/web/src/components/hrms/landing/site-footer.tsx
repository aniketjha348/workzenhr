import Link from "next/link"
import { ArrowUp, Heart, LockKeyhole, Mail, Scale, ShieldCheck } from "lucide-react"
import { WorkZenLogo } from "@/components/hrms/logo"
import { ADMIN_HOST, hostUrl } from "@/lib/host"
import { NAV_LINKS } from "./data-navigation"

export function SiteFooter() {
  return (
    <footer className="sticky top-full mt-auto border-t border-stone-200 bg-white">
      <div className="mx-auto max-w-6xl px-4 py-14 sm:px-6">
        <div className="grid gap-10 sm:grid-cols-2 lg:grid-cols-5">
          {/* Brand column */}
          <div className="lg:col-span-2">
            <Link href="/" aria-label="WorkZen HR — home" className="inline-flex rounded-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
              <WorkZenLogo />
            </Link>
            <p className="mt-3.5 max-w-xs text-sm leading-relaxed text-stone-500">
              Enterprise HRMS for Indian companies — employee records, attendance, leave, payroll,
              recruitment and performance, with EPF, ESIC, PT and TDS compliance built in.
            </p>
            <a
              href="mailto:support@workzenhr.in"
              className="mt-4 inline-flex items-center gap-2 text-xs font-medium text-stone-600 hover:text-emerald-700"
            >
              <Mail className="h-3.5 w-3.5 text-stone-400" />
              support@workzenhr.in
            </a>
          </div>

          {/* Product Links */}
          <div>
            <p className="text-xs font-semibold uppercase tracking-wider text-stone-500">Product</p>
            <ul className="mt-3 space-y-2 text-sm text-stone-600">
              {NAV_LINKS.map((link) => (
                <li key={link.label}>
                  <Link href={link.path} className="rounded-sm hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
                    {link.label}
                  </Link>
                </li>
              ))}
            </ul>
          </div>

          {/* Workspace Links */}
          <div>
            <p className="text-xs font-semibold uppercase tracking-wider text-stone-500">Workspace</p>
            <ul className="mt-3 space-y-2 text-sm text-stone-600">
              <li>
                <Link href="/login" className="rounded-sm hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
                  Find workspace
                </Link>
              </li>
              <li>
                <Link href="/signup" className="rounded-sm hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
                  Create new workspace
                </Link>
              </li>
              <li>
                <a href={`https://${hostUrl(ADMIN_HOST, "/login")}`} className="rounded-sm hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">
                  Platform administration
                </a>
              </li>
            </ul>
          </div>

          {/* Compliance & Trust */}
          <div>
            <p className="text-xs font-semibold uppercase tracking-wider text-stone-500">Trust & Security</p>
            <ul className="mt-3 space-y-2 text-xs text-stone-600">
              <li className="flex items-center gap-2">
                <LockKeyhole className="h-3.5 w-3.5 text-emerald-700" />
                Tenant-isolated data
              </li>
              <li className="flex items-center gap-2">
                <ShieldCheck className="h-3.5 w-3.5 text-emerald-700" />
                Role-based access control
              </li>
              <li className="flex items-center gap-2">
                <Scale className="h-3.5 w-3.5 text-emerald-700" />
                India statutory payroll
              </li>
              <li className="flex items-center gap-2">
                <ShieldCheck className="h-3.5 w-3.5 text-emerald-700" />
                DPDP-aware data handling
              </li>
            </ul>
          </div>
        </div>

        {/* Bottom Bar */}
        <div className="mt-12 flex flex-col items-center justify-between gap-3 border-t border-stone-100 pt-6 sm:flex-row">
          <p className="flex items-center gap-1.5 text-xs text-stone-500">
            © {new Date().getFullYear()} WorkZen HR · Made in India
            <Heart className="h-3 w-3 fill-emerald-600 text-emerald-600" aria-hidden="true" />
          </p>
          <div className="flex items-center gap-4 text-xs text-stone-500">
            <Link href="/privacy" className="rounded-sm hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">Privacy</Link>
            <Link href="/terms" className="rounded-sm hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600">Terms</Link>
            <span>All prices in INR, excl. GST</span>
            <button
              type="button"
              onClick={() => window.scrollTo({ top: 0, behavior: "smooth" })}
              className="inline-flex items-center gap-1 rounded-sm px-1 font-medium transition-colors hover:text-stone-900"
            >
              <ArrowUp className="h-3.5 w-3.5" /> Back to top
            </button>
          </div>
        </div>
      </div>
    </footer>
  )
}
