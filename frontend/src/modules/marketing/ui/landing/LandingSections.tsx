import type { ReactNode } from "react";
import { SITE_URL } from "@/config/app";
import { LogoMark } from "@/components/shared/Logo";
import { LANDING_NAV } from "./landing-nav";
import { LandingMobileNav } from "./LandingMobileNav.client";

/**
 * Server-rendered chrome + sections for the crawlable marketing landing
 * pages (/hrms-software, /payroll-software-india, /pricing). These pages
 * intentionally live OUTSIDE the client SPA shell so search engines and
 * AI crawlers receive real HTML with headings, links and structured data.
 */

const FOOTER_COLS: { title: string; links: { label: string; href: string }[] }[] = [
  {
    title: "Product",
    links: [
      { label: "HRMS software in India", href: "/hrms-software" },
      { label: "Payroll software in India", href: "/payroll-software-india" },
      { label: "Pricing", href: "/pricing" },
      { label: "Home", href: "/" },
    ],
  },
  {
    title: "Solutions",
    links: [
      { label: "Free HRMS software", href: "/free-hrms-software-india" },
      { label: "Biometric attendance", href: "/biometric-attendance-software" },
      { label: "Employee self-service", href: "/employee-self-service-software" },
      { label: "Small-business payroll", href: "/payroll-software-for-small-business-india" },
      { label: "Leave management", href: "/leave-management-software" },
      { label: "HRMS for small business", href: "/hrms-for-small-business-india" },
    ],
  },
  {
    title: "Guides",
    links: [
      { label: "All guides", href: "/guides" },
      { label: "HRMS vs spreadsheets", href: "/guides/hrms-vs-spreadsheets-indian-companies" },
      { label: "Monthly payroll checklist", href: "/guides/monthly-indian-payroll-processing-checklist" },
      { label: "PF, ESI, PT and TDS", href: "/guides/pf-esi-professional-tax-tds-explained" },
    ],
  },
  {
    title: "Company",
    links: [
      { label: "About WorkZen HR", href: "/about" },
      { label: "Contact", href: "/contact" },
      { label: "Product evidence", href: "/evidence" },
      { label: "Book a demo", href: "/demo" },
      { label: "Careers", href: "/careers" },
      { label: "Start free", href: "/signup" },
    ],
  },
  {
    title: "Legal",
    links: [
      { label: "Privacy", href: "/privacy" },
      { label: "Terms", href: "/terms" },
      { label: "Security", href: "/security" },
      { label: "DPA", href: "/dpa" },
    ],
  },
];

export function LandingShell({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col bg-background text-foreground">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-(--layer-system) focus:rounded-md focus:bg-background focus:px-4 focus:py-2 focus:text-sm focus:font-medium focus:shadow-md"
      >
        Skip to content
      </a>
      <header className="sticky top-0 z-(--layer-sticky) border-b bg-background/80 backdrop-blur">
        <div className="mx-auto flex h-16 w-full max-w-6xl items-center justify-between px-4 sm:px-6 lg:px-8">
          <a href="/" className="inline-flex items-center gap-2.5 font-semibold tracking-tight" aria-label="WorkZen HR home">
            <LogoMark />
            <span>WorkZen</span>
          </a>
          <nav aria-label="Marketing" className="hidden items-center gap-6 text-sm md:flex">
            {LANDING_NAV.map((item) => (
              <a key={item.href} href={item.href} className="text-muted-foreground transition-colors hover:text-foreground">
                {item.label}
              </a>
            ))}
          </nav>
          <div className="flex items-center gap-2 sm:gap-3">
            <a
              href="/demo"
              className="hidden text-sm font-medium text-muted-foreground transition-colors hover:text-foreground sm:inline"
            >
              Book a demo
            </a>
            <a
              href="/signup"
              className="inline-flex h-9 items-center rounded-md bg-primary px-4 text-sm font-medium text-primary-foreground transition-colors hover:bg-primary/90"
            >
              Start free
            </a>
            <LandingMobileNav />
          </div>
        </div>
      </header>

      <main id="main-content" tabIndex={-1} className="flex-1 outline-none">{children}</main>

      <footer className="border-t bg-muted/20">
        <div className="mx-auto grid w-full max-w-6xl gap-8 px-4 py-12 sm:grid-cols-2 sm:px-6 lg:grid-cols-6 lg:px-8">
          <div>
            <a href="/" className="inline-flex items-center gap-2.5 font-semibold tracking-tight" aria-label="WorkZen HR home">
              <LogoMark />
              <span>WorkZen</span>
            </a>
            <p className="mt-3 max-w-xs text-sm text-muted-foreground">
              <span className="font-medium text-foreground">WorkZen HR</span> is the
              official HRMS and payroll software at workzenhr.in for Indian companies —
              employees, attendance, leave, PF/ESI/PT/TDS payroll, recruitment and
              performance in one secure workspace.
            </p>
          </div>
          {FOOTER_COLS.map((col) => (
            <nav key={col.title} aria-label={col.title}>
              <h2 className="text-sm font-semibold">{col.title}</h2>
              <ul className="mt-3 space-y-2 text-sm">
                {col.links.map((link) => (
                  <li key={link.href + link.label}>
                    <a href={link.href} className="text-muted-foreground transition-colors hover:text-foreground">
                      {link.label}
                    </a>
                  </li>
                ))}
              </ul>
            </nav>
          ))}
        </div>
        <div className="border-t">
          <p className="mx-auto w-full max-w-6xl px-4 py-5 text-xs text-muted-foreground sm:px-6 lg:px-8">
            © 2026 WorkZen HR. All rights reserved. ·{" "}
            <a href="mailto:support@workzenhr.in" className="underline-offset-2 hover:text-foreground hover:underline">
              support@workzenhr.in
            </a>
          </p>
        </div>
      </footer>
    </div>
  );
}

export function LandingSection({
  id,
  title,
  intro,
  children,
}: {
  id?: string;
  title: string;
  intro?: string;
  children: ReactNode;
}) {
  return (
    <section id={id} aria-labelledby={id ? `${id}-heading` : undefined} className="py-10 sm:py-12">
      <h2 id={id ? `${id}-heading` : undefined} className="text-2xl font-semibold tracking-tight sm:text-3xl">
        {title}
      </h2>
      {intro ? <p className="mt-3 max-w-3xl text-base leading-relaxed text-muted-foreground">{intro}</p> : null}
      <div className="mt-6">{children}</div>
    </section>
  );
}

export function FeatureGrid({ items }: { items: { title: string; desc: string }[] }) {
  return (
    <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      {items.map((item) => (
        <article key={item.title} className="rounded-lg border bg-card p-5 shadow-sm">
          <h3 className="text-base font-semibold">{item.title}</h3>
          <p className="mt-2 text-sm leading-relaxed text-muted-foreground">{item.desc}</p>
        </article>
      ))}
    </div>
  );
}

export function StepsList({ steps }: { steps: { title: string; desc: string }[] }) {
  return (
    <ol className="space-y-4">
      {steps.map((step, i) => (
        <li key={step.title} className="flex gap-4">
          <span
            aria-hidden="true"
            className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-primary text-sm font-semibold text-primary-foreground"
          >
            {i + 1}
          </span>
          <div>
            <h3 className="font-semibold">{step.title}</h3>
            <p className="mt-1 text-sm leading-relaxed text-muted-foreground">{step.desc}</p>
          </div>
        </li>
      ))}
    </ol>
  );
}

export function FaqList({ faqs }: { faqs: readonly { q: string; a: string }[] }) {
  return (
    <div className="space-y-6">
      {faqs.map((faq) => (
        <div key={faq.q}>
          <h3 className="font-semibold">{faq.q}</h3>
          <p className="mt-1.5 max-w-3xl text-sm leading-relaxed text-muted-foreground">{faq.a}</p>
        </div>
      ))}
    </div>
  );
}

export function CtaBand({ title, text }: { title: string; text: string }) {
  return (
    <section className="relative overflow-hidden rounded-3xl bg-gradient-mixed px-6 py-12 text-center text-white sm:px-10 sm:py-16">
      <div aria-hidden="true" className="pointer-events-none absolute inset-0">
        <div className="absolute -left-10 -top-10 h-64 w-64 rounded-full bg-white/10 blur-3xl" />
        <div className="absolute -bottom-16 -right-10 h-80 w-80 rounded-full bg-white/10 blur-3xl" />
      </div>
      <h2 className="relative text-2xl font-semibold tracking-tight sm:text-3xl">{title}</h2>
      <p className="relative mx-auto mt-3 max-w-xl text-sm leading-relaxed text-white/90">{text}</p>
      <div className="relative mt-6 flex flex-wrap items-center justify-center gap-3">
        <a
          href="/signup"
          className="inline-flex h-11 items-center rounded-md bg-white px-5 text-sm font-semibold text-brand-panel transition-colors hover:bg-white/90"
        >
          Start free
        </a>
        <a
          href="/demo"
          className="inline-flex h-11 items-center rounded-md border border-white/40 px-5 text-sm font-semibold text-white transition-colors hover:bg-white/10"
        >
          Book a demo
        </a>
      </div>
    </section>
  );
}

export function FaqJsonLd({ faqs }: { faqs: readonly { q: string; a: string }[] }) {
  if (faqs.length === 0) return null;
  return (
    <script
      type="application/ld+json"
      dangerouslySetInnerHTML={{
        __html: JSON.stringify({
          "@context": "https://schema.org",
          "@type": "FAQPage",
          mainEntity: faqs.map((faq) => ({
            "@type": "Question",
            name: faq.q,
            acceptedAnswer: { "@type": "Answer", text: faq.a },
          })),
        }),
      }}
    />
  );
}

export function BreadcrumbJsonLd({ trail }: { trail: { name: string; path: string }[] }) {
  return (
    <script
      type="application/ld+json"
      dangerouslySetInnerHTML={{
        __html: JSON.stringify({
          "@context": "https://schema.org",
          "@type": "BreadcrumbList",
          itemListElement: trail.map((item, i) => ({
            "@type": "ListItem",
            position: i + 1,
            name: item.name,
            item: `${SITE_URL}${item.path}`,
          })),
        }),
      }}
    />
  );
}

export function PageWrap({ children }: { children: ReactNode }) {
  return <div className="mx-auto w-full max-w-6xl px-4 sm:px-6 lg:px-8">{children}</div>;
}
