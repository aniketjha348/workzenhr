"use client";

// Footer — brand + contact block, four link columns, and a legal bottom row.
import { Mail } from "lucide-react";
import { APP_TAGLINE } from "@/config/app";
import { Link, navigate, scrollToSection } from "@/components/layout/router.client";
import { Logo } from "@/components/shared/Logo";

type FooterLinkItem =
  | { kind: "section"; label: string; target: string }
  | { kind: "route"; label: string; to: string }
  | { kind: "external"; label: string; href: string };

const PRODUCT_LINKS: FooterLinkItem[] = [
  { kind: "section", label: "Features", target: "features" },
  { kind: "section", label: "Pricing", target: "pricing" },
  { kind: "section", label: "Dashboard preview", target: "product" },
  { kind: "section", label: "Integrations", target: "integrations" },
];

const COMPANY_LINKS: FooterLinkItem[] = [
  { kind: "route", label: "About", to: "/about" },
  { kind: "route", label: "Contact", to: "/contact" },
  { kind: "route", label: "Book a demo", to: "/demo" },
  { kind: "route", label: "Careers", to: "/careers" },
];

const COMPARE_LINKS: FooterLinkItem[] = [
  { kind: "external", label: "All comparisons", href: "/compare" },
  { kind: "external", label: "WorkZen vs Keka", href: "/compare/keka" },
  { kind: "external", label: "WorkZen vs greytHR", href: "/compare/greythr" },
  { kind: "external", label: "WorkZen vs HROne", href: "/compare/hrone" },
  { kind: "external", label: "WorkZen vs Rippling", href: "/compare/rippling" },
  { kind: "external", label: "WorkZen vs Frappe HR", href: "/compare/frappe-hr" },
];

const RESOURCE_LINKS: FooterLinkItem[] = [
  { kind: "route", label: "HRMS software in India", to: "/hrms-software" },
  { kind: "route", label: "Payroll software in India", to: "/payroll-software-india" },
  { kind: "external", label: "PF, ESI, PT & TDS guide", href: "/guides/pf-esi-professional-tax-tds-explained" },
  { kind: "external", label: "Biometric sync guide", href: "/guides/biometric-attendance-integration-guide" },
  { kind: "external", label: "Guides", href: "/guides" },
  { kind: "external", label: "Free HRMS software", href: "/free-hrms-software-india" },
  { kind: "external", label: "Biometric attendance", href: "/biometric-attendance-software" },
  { kind: "route", label: "Product evidence", to: "/evidence" },
];

const LEGAL_LINKS: FooterLinkItem[] = [
  { kind: "route", label: "Privacy", to: "/privacy" },
  { kind: "route", label: "Terms", to: "/terms" },
  { kind: "route", label: "Security", to: "/security" },
  { kind: "route", label: "DPA", to: "/dpa" },
];

export function Footer() {
  const year = new Date().getFullYear();

  return (
    <footer className="mt-auto border-t bg-muted/20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <div className="grid gap-10 py-14 sm:grid-cols-2 lg:grid-cols-7">
          {/* Brand + contact block */}
          <div className="lg:col-span-2">
            <Link
              to="/"
              aria-label="WorkZen HR — home"
              className="inline-flex rounded-md outline-none focus-visible:ring-2 focus-visible:ring-ring"
            >
              <Logo />
            </Link>
            <p className="mt-4 max-w-xs text-sm leading-relaxed text-muted-foreground">
              {APP_TAGLINE}.{" "}
              <span className="font-medium text-foreground">WorkZen HR</span> is the
              official HRMS and payroll software at workzenhr.in for Indian companies —
              PF, ESI, PT and TDS handled.
            </p>
            <a
              href="mailto:support@workzenhr.in"
              className="mt-5 inline-flex items-center gap-2 rounded-md py-1 text-sm font-medium text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
            >
              <Mail className="h-4 w-4" aria-hidden="true" />
              support@workzenhr.in
            </a>
            <p className="mt-1.5 text-xs text-muted-foreground">
              For billing, onboarding and support.
            </p>
          </div>

          <FooterColumn title="Product" links={PRODUCT_LINKS} />
          <FooterColumn title="Compare" links={COMPARE_LINKS} />
          <FooterColumn title="Resources" links={RESOURCE_LINKS} />
          <FooterColumn title="Company" links={COMPANY_LINKS} />
          <FooterColumn title="Legal" links={LEGAL_LINKS} />
        </div>

        <div className="flex flex-col items-center justify-between gap-4 border-t py-6 sm:flex-row">
          <p className="text-xs text-muted-foreground">© {year} WorkZen HR. All rights reserved.</p>
          <div className="flex items-center gap-3">
            <Link
              to="/admin/login"
              className="rounded-md py-1 text-xs text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring max-sm:py-2.5"
            >
              Platform admin
            </Link>
          </div>
        </div>
      </div>
    </footer>
  );
}

function FooterColumn({ title, links }: { title: string; links: FooterLinkItem[] }) {
  return (
    <nav aria-label={`${title} links`}>
      <h2 className="text-sm font-semibold tracking-tight">{title}</h2>
      <ul className="mt-4 space-y-2.5 max-sm:space-y-0">
        {links.map((link) => (
          <li key={link.label}>
            {link.kind === "section" ? (
              <a
                href={`#${link.target}`}
                onClick={(e) => {
                  e.preventDefault();
                  scrollToSection(link.target);
                }}
                className="inline-block rounded-sm py-1 text-sm text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
              >
                {link.label}
              </a>
            ) : link.kind === "route" ? (
              <Link
                to={link.to}
                className="inline-block rounded-sm py-1 text-sm text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
              >
                {link.label}
              </Link>
            ) : (
              <a
                href={link.href}
                className="inline-block rounded-sm py-1 text-sm text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
              >
                {link.label}
              </a>
            )}
          </li>
        ))}
      </ul>
    </nav>
  );
}
