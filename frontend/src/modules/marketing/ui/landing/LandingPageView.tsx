import { brandWebPageJsonLd } from "@/modules/marketing/brand-entity";
import type { LandingPageContent } from "@/modules/marketing/content/landing-pages";
import {
  BreadcrumbJsonLd,
  CtaBand,
  FaqJsonLd,
  FaqList,
  FeatureGrid,
  LandingSection,
  LandingShell,
  PageWrap,
  StepsList,
} from "./LandingSections";

/** Shared renderer for the search-intent landing pages (issue #132). */
export function LandingPageView({ page }: { page: LandingPageContent }) {
  const jsonLd = brandWebPageJsonLd({
    path: `/${page.slug}`,
    name: page.metaTitle,
    description: page.metaDescription,
    type: "WebPage",
  });

  return (
    <LandingShell>
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{ __html: JSON.stringify(jsonLd) }}
      />
      <BreadcrumbJsonLd
        trail={[
          { name: "Home", path: "/" },
          { name: page.h1, path: `/${page.slug}` },
        ]}
      />
      <FaqJsonLd faqs={page.faqs} />
      <PageWrap>
        <div className="pb-4 pt-12 sm:pt-16">
          <h1 className="max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            {page.h1}
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            {page.intro}
          </p>
          {page.introParagraphs.map((paragraph) => (
            <p
              key={paragraph}
              className="mt-4 max-w-2xl text-pretty text-sm leading-relaxed text-muted-foreground"
            >
              {paragraph}
            </p>
          ))}
          <div className="mt-8 flex flex-wrap gap-3">
            <a
              href="/signup"
              className="inline-flex h-11 items-center rounded-md bg-primary px-5 text-sm font-semibold text-primary-foreground transition-colors hover:bg-primary/90"
            >
              Start free
            </a>
            <a
              href="/pricing"
              className="inline-flex h-11 items-center rounded-md border px-5 text-sm font-semibold transition-colors hover:bg-accent"
            >
              See pricing
            </a>
          </div>
        </div>

        {page.sections.map((section) => (
          <LandingSection
            key={section.id}
            id={section.id}
            title={section.heading}
            intro={section.intro}
          >
            {section.paragraphs?.map((paragraph) => (
              <p
                key={paragraph}
                className="mt-3 max-w-3xl text-sm leading-relaxed text-muted-foreground"
              >
                {paragraph}
              </p>
            ))}
            {section.items ? (
              <div className="mt-5">
                <FeatureGrid items={section.items} />
              </div>
            ) : null}
            {section.steps ? (
              <div className="mt-5">
                <StepsList steps={section.steps} />
              </div>
            ) : null}
          </LandingSection>
        ))}

        <LandingSection id="faq" title="Frequently asked questions">
          <FaqList faqs={page.faqs} />
        </LandingSection>

        <LandingSection id="related" title="Related pages">
          <ul className="grid gap-3 sm:grid-cols-3">
            {page.related.map((link) => (
              <li key={link.href} className="rounded-lg border bg-card p-4 shadow-xs">
                <a
                  href={link.href}
                  className="text-sm font-semibold text-primary-strong underline-offset-4 hover:underline"
                >
                  {link.label}
                </a>
                <p className="mt-1.5 text-sm leading-relaxed text-muted-foreground">{link.desc}</p>
              </li>
            ))}
          </ul>
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand title={page.ctaTitle} text={page.ctaText} />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
