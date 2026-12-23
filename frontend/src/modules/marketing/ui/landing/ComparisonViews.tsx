import { ArrowRight, CheckCircle2, Scale, ShieldCheck } from "lucide-react";
import { brandWebPageJsonLd } from "@/modules/marketing/brand-entity";
import { COMPARISONS, type ComparisonPage } from "@/modules/marketing/content/comparisons";
import {
  BreadcrumbJsonLd,
  CtaBand,
  FaqJsonLd,
  FaqList,
  LandingSection,
  LandingShell,
  PageWrap,
} from "./LandingSections";

export function CompareHubView() {
  return (
    <LandingShell>
      <PageWrap>
        <BreadcrumbJsonLd
          trail={[
            { name: "Home", path: "/" },
            { name: "Compare HRMS software", path: "/compare" },
          ]}
        />
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{
            __html: JSON.stringify(
              brandWebPageJsonLd({
                path: "/compare",
                name: "Compare WorkZen HR vs Keka, greytHR, HROne, Rippling & Frappe HR",
                description:
                  "Side-by-side factual comparisons of WorkZen HR against leading Indian and global HRMS platforms.",
              }),
            ),
          }}
        />
        <div className="pb-6 pt-12 sm:pt-16">
          <span className="inline-flex items-center gap-1.5 rounded-full border border-primary/20 bg-primary/10 px-3 py-1 text-xs font-medium text-primary-strong">
            <Scale className="h-3.5 w-3.5" aria-hidden="true" />
            Honest HRMS comparisons
          </span>
          <h1 className="mt-4 max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            How WorkZen HR compares to leading HRMS platforms
          </h1>
          <p className="mt-4 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            Clear, fact-based comparisons across pricing transparency, Indian statutory payroll
            (PF, ESI, PT, TDS), biometric device support, Hindi self-service, employee ID cards,
            and database-layer tenant isolation.
          </p>
        </div>

        <div className="grid gap-4 pb-8 sm:grid-cols-2 lg:grid-cols-3">
          {COMPARISONS.map((c) => (
            <a
              key={c.slug}
              href={`/compare/${c.slug}`}
              className="group flex flex-col rounded-lg border border-border bg-card p-6 shadow-xs transition-[border-color,box-shadow,transform] hover:-translate-y-0.5 hover:border-primary/40 hover:shadow-lg"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-semibold uppercase tracking-wider text-primary-strong">
                  Comparison
                </span>
                <ArrowRight
                  className="h-4 w-4 text-muted-foreground transition-transform group-hover:translate-x-0.5 group-hover:text-primary-strong"
                  aria-hidden="true"
                />
              </div>
              <h2 className="mt-3 text-xl font-semibold tracking-tight text-foreground">
                WorkZen HR vs {c.competitor}
              </h2>
              <p className="mt-2 line-clamp-3 text-sm leading-relaxed text-muted-foreground">
                {c.summary}
              </p>
              <div className="mt-auto border-t border-border/60 pt-4 text-xs font-medium text-primary-strong">
                Read full comparison →
              </div>
            </a>
          ))}
        </div>

        <LandingSection
          id="snapshot"
          title="Quick comparison snapshot"
          intro="A factual overview of how WorkZen HR positions itself against common alternatives in India."
        >
          <p className="mb-2 text-xs text-muted-foreground sm:hidden">Scroll the table sideways to see all columns →</p>
          <div className="overflow-x-auto rounded-lg border border-border bg-card shadow-xs">
            <table aria-labelledby="snapshot-heading" className="w-full min-w-[680px] border-collapse text-left text-sm">
              <caption className="sr-only">Quick comparison of WorkZen HR against Keka, greytHR, HROne, Rippling and Frappe HR</caption>
              <thead>
                <tr className="border-b border-border bg-muted/50">
                  <th scope="col" className="sticky left-0 z-10 bg-muted/95 px-4 py-3 font-semibold text-foreground">Platform</th>
                  <th scope="col" className="px-4 py-3 font-semibold text-foreground">Best for</th>
                  <th scope="col" className="px-4 py-3 font-semibold text-foreground">Public INR Pricing</th>
                  <th scope="col" className="px-4 py-3 font-semibold text-foreground">Hosted Free Plan</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                <tr className="bg-primary/5">
                  <th scope="row" className="sticky left-0 z-10 border-r border-border bg-card px-4 py-3 font-semibold text-primary-strong">WorkZen HR</th>
                  <td className="px-4 py-3 text-muted-foreground">Indian startups &amp; SMBs wanting fast setup &amp; statutory payroll</td>
                  <td className="px-4 py-3 text-foreground">Free plan + per-employee paid plans</td>
                  <td className="px-4 py-3 font-medium text-primary-strong">Yes — 10 employees</td>
                </tr>
                {COMPARISONS.map((c) => (
                  <tr key={c.slug} className="hover:bg-muted/30">
                    <th scope="row" className="sticky left-0 z-10 border-r border-border bg-card px-4 py-3 font-medium">
                      <a href={`/compare/${c.slug}`} className="text-foreground underline-offset-2 hover:text-primary-strong hover:underline">
                        {c.competitor}
                      </a>
                    </th>
                    <td className="px-4 py-3 text-muted-foreground">{c.bestForCompetitor}</td>
                    <td className="px-4 py-3 text-muted-foreground">
                      {c.slug === "rippling" ? "Primarily USD quote" : c.slug === "frappe-hr" ? "Self-hosted / cloud" : "Quote / plan-based"}
                    </td>
                    <td className="px-4 py-3 text-muted-foreground">
                      {c.slug === "frappe-hr" ? "OSS (self-hosted)" : "Verify current plan"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </LandingSection>

        <CtaBand
          title="Try WorkZen HR free — no sales call required"
          text="Launch an isolated workspace for up to 10 employees at your own subdomain in seconds. Upgrade only when you need payroll, recruitment or performance."
        />
      </PageWrap>
    </LandingShell>
  );
}

export function ComparisonDetailView({ page }: { page: ComparisonPage }) {
  return (
    <LandingShell>
      <PageWrap>
        <BreadcrumbJsonLd
          trail={[
            { name: "Home", path: "/" },
            { name: "Compare", path: "/compare" },
            { name: `WorkZen HR vs ${page.competitor}`, path: `/compare/${page.slug}` },
          ]}
        />
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{
            __html: JSON.stringify(
              brandWebPageJsonLd({
                path: `/compare/${page.slug}`,
                name: page.metaTitle,
                description: page.metaDescription,
              }),
            ),
          }}
        />
        <FaqJsonLd faqs={page.faqs} />

        <div className="pb-6 pt-12 sm:pt-16">
          <a
            href="/compare"
            className="text-xs font-medium text-muted-foreground transition-colors hover:text-primary-strong"
          >
            ← All comparisons
          </a>
          <h1 className="mt-4 max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            {page.h1}
          </h1>
          <p className="mt-4 max-w-3xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            {page.summary}
          </p>
          <p className="mt-2 text-xs text-muted-foreground">Last reviewed: {page.updated}</p>
        </div>

        <div className="grid gap-4 pb-8 md:grid-cols-2">
          <div className="rounded-lg border border-primary/30 bg-primary/5 p-5">
            <p className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-primary-strong">
              <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
              Best fit for WorkZen HR
            </p>
            <p className="mt-2 text-sm leading-relaxed text-foreground">{page.bestForWorkzen}</p>
          </div>
          <div className="rounded-lg border border-border bg-card p-5">
            <p className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              <ShieldCheck className="h-4 w-4" aria-hidden="true" />
              Best fit for {page.competitor}
            </p>
            <p className="mt-2 text-sm leading-relaxed text-muted-foreground">{page.bestForCompetitor}</p>
          </div>
        </div>

        <LandingSection
          id="comparison-table"
          title="Feature-by-feature comparison"
          intro={
            "WorkZen HR prices every plan in Indian rupees on its pricing page, runs PF, ESI, professional tax and TDS on versioned rule sets, and gives every new company a free workspace for up to 10 employees. Competitor rows describe publicly stated platform positioning; check each vendor's current plans before deciding."
          }
        >
          <p className="mb-2 text-xs text-muted-foreground sm:hidden">Scroll the table sideways to see all columns →</p>
          <div className="overflow-x-auto rounded-lg border border-border bg-card shadow-xs">
            <table aria-labelledby="comparison-table-heading" className="w-full min-w-[600px] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-border bg-muted/50">
                  <th scope="col" className="sticky left-0 z-10 min-w-[116px] border-r border-border bg-muted/95 px-4 py-3 font-semibold text-foreground sm:w-1/4">Category</th>
                  <th scope="col" className="w-[37.5%] bg-primary/5 px-4 py-3 font-semibold text-primary-strong">WorkZen HR</th>
                  <th scope="col" className="w-[37.5%] px-4 py-3 font-semibold text-foreground">{page.competitor}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {page.rows.map((row) => (
                  <tr key={row.dimension} className="hover:bg-muted/20">
                    <th scope="row" className="sticky left-0 z-10 border-r border-border bg-card px-4 py-3 font-medium text-foreground">{row.dimension}</th>
                    <td className="bg-primary/[0.03] px-4 py-3 font-medium text-foreground">{row.workzen}</td>
                    <td className="px-4 py-3 text-muted-foreground">{row.competitor}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </LandingSection>

        <LandingSection
          id="why-workzen"
          title={`Why Indian teams choose WorkZen HR over ${page.competitor}`}
        >
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {page.whySwitch.map((item) => (
              <div key={item.title} className="rounded-lg border border-border bg-card p-5 shadow-xs">
                <h3 className="text-base font-semibold text-foreground">{item.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-muted-foreground">{item.desc}</p>
              </div>
            ))}
          </div>
        </LandingSection>

        <LandingSection id="faq" title="Frequently asked questions">
          <FaqList faqs={page.faqs} />
        </LandingSection>

        <LandingSection id="more-comparisons" title="Compare more HRMS platforms">
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {COMPARISONS.filter((c) => c.slug !== page.slug).map((c) => (
              <a
                key={c.slug}
                href={`/compare/${c.slug}`}
                className="rounded-lg border border-border bg-card px-4 py-3 text-sm font-medium text-foreground transition-colors hover:border-primary/40 hover:text-primary-strong"
              >
                WorkZen HR vs {c.shortName} →
              </a>
            ))}
          </div>
        </LandingSection>

        <LandingSection id="explore-workzen" title="See WorkZen HR for yourself">
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            <a
              href="/pricing"
              className="rounded-lg border border-border bg-card px-4 py-3 text-sm font-medium text-foreground transition-colors hover:border-primary/40 hover:text-primary-strong"
            >
              Pricing in Indian rupees — free plan up to 10 employees, paid plans from ₹149 per employee/month →
            </a>
            <a
              href="/biometric-attendance-software"
              className="rounded-lg border border-border bg-card px-4 py-3 text-sm font-medium text-foreground transition-colors hover:border-primary/40 hover:text-primary-strong"
            >
              Biometric attendance sync (ZKTeco/eSSL, Matrix, Hikvision) →
            </a>
            <a
              href="/guides/pf-esi-professional-tax-tds-explained"
              className="rounded-lg border border-border bg-card px-4 py-3 text-sm font-medium text-foreground transition-colors hover:border-primary/40 hover:text-primary-strong"
            >
              PF, ESI, professional tax and TDS explained for employers →
            </a>
            <a
              href="/employee-self-service-software"
              className="rounded-lg border border-border bg-card px-4 py-3 text-sm font-medium text-foreground transition-colors hover:border-primary/40 hover:text-primary-strong"
            >
              Employee self-service in English and Hindi →
            </a>
            <a
              href="/guides"
              className="rounded-lg border border-border bg-card px-4 py-3 text-sm font-medium text-foreground transition-colors hover:border-primary/40 hover:text-primary-strong"
            >
              HRMS and payroll guides for Indian companies →
            </a>
            <a
              href="/about"
              className="rounded-lg border border-border bg-card px-4 py-3 text-sm font-medium text-foreground transition-colors hover:border-primary/40 hover:text-primary-strong"
            >
              About WorkZen HR — official domain workzenhr.in →
            </a>
          </div>
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand
            title="See WorkZen HR with your own team data"
            text="Start free for up to 10 employees — no credit card, instant subdomain, full CSV export anytime."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
