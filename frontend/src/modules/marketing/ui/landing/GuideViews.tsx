import { SITE_URL } from "@/config/app";
import { BRAND, SOCIAL_IMAGE, brandWebPageJsonLd } from "@/modules/marketing/brand-entity";
import type { GuideArticle } from "@/modules/marketing/content/guides";
import { GUIDES } from "@/modules/marketing/content/guides";
import {
  BreadcrumbJsonLd,
  CtaBand,
  FaqJsonLd,
  FaqList,
  LandingSection,
  LandingShell,
  PageWrap,
} from "./LandingSections";

export function GuidesIndexView() {
  const jsonLd = brandWebPageJsonLd({
    path: "/guides",
    name: "WorkZen HR Guides — HR, Attendance and Indian Payroll",
    description:
      "Practical guides for Indian employers on HRMS selection, attendance integration, monthly payroll processing, statutory deductions and total cost.",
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
          { name: "Guides", path: "/guides" },
        ]}
      />
      <PageWrap>
        <div className="pb-4 pt-12 sm:pt-16">
          <h1 className="max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            WorkZen HR guides
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            Practical articles for founders, HR leads and finance teams in India: choosing an HRMS,
            connecting attendance, running monthly payroll and understanding statutory deductions.
          </p>
        </div>

        <LandingSection
          id="articles"
          title="All articles"
          intro="Each guide is original, reviewed where statutory topics are involved, and links to the product pages that show the related workflow."
        >
          <div className="grid gap-4 sm:grid-cols-2">
            {GUIDES.map((guide) => (
              <article key={guide.slug} className="rounded-lg border bg-card p-5 shadow-sm">
                <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
                  {guide.readingMinutes} min read
                </p>
                <h3 className="mt-2 text-lg font-semibold">
                  <a
                    href={`/guides/${guide.slug}`}
                    className="underline-offset-4 hover:underline"
                  >
                    {guide.title}
                  </a>
                </h3>
                <p className="mt-2 text-sm leading-relaxed text-muted-foreground">{guide.excerpt}</p>
                <p className="mt-4 text-sm">
                  <a
                    href={`/guides/${guide.slug}`}
                    className="font-medium text-primary-strong underline-offset-4 hover:underline"
                  >
                    Read guide
                  </a>
                </p>
              </article>
            ))}
          </div>
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand
            title="See the workflow behind these guides"
            text="Start free for up to 10 employees, or book a demo to walk through attendance, leave and payroll with your own data."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}

export function GuideArticleView({ guide }: { guide: GuideArticle }) {
  const url = `${SITE_URL}/guides/${guide.slug}`;
  const webPage = brandWebPageJsonLd({
    path: `/guides/${guide.slug}`,
    name: guide.metaTitle,
    description: guide.metaDescription,
    type: "WebPage",
  });
  const articleJsonLd = {
    "@context": "https://schema.org",
    "@type": "Article",
    "@id": `${url}#article`,
    headline: guide.title,
    description: guide.metaDescription,
    datePublished: guide.published,
    dateModified: guide.updated,
    inLanguage: "en-IN",
    image: [SOCIAL_IMAGE.url],
    author: { "@id": BRAND.orgId, name: "WorkZen HR editorial team" },
    publisher: { "@id": BRAND.orgId },
    isPartOf: { "@id": BRAND.websiteId },
    mainEntityOfPage: url,
  };

  return (
    <LandingShell>
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{ __html: JSON.stringify(webPage) }}
      />
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{ __html: JSON.stringify(articleJsonLd) }}
      />
      <BreadcrumbJsonLd
        trail={[
          { name: "Home", path: "/" },
          { name: "Guides", path: "/guides" },
          { name: guide.title, path: `/guides/${guide.slug}` },
        ]}
      />
      <FaqJsonLd faqs={guide.faqs} />
      <PageWrap>
        <article className="pb-4 pt-12 sm:pt-16">
          <p className="text-sm font-medium text-muted-foreground">
            <a href="/guides" className="underline-offset-4 hover:underline">
              Guides
            </a>{" "}
            · By WorkZen HR editorial team · {guide.readingMinutes} min read · Updated{" "}
            <time dateTime={guide.updated}>{guide.updated}</time>
          </p>
          <h1 className="mt-4 max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            {guide.title}
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            {guide.excerpt}
          </p>
        </article>

        {guide.sections.map((section) => (
          <LandingSection key={section.id} id={section.id} title={section.heading}>
            {section.blocks.map((block, index) => {
              if (block.type === "paragraph") {
                return (
                  <p
                    key={index}
                    className="mt-3 max-w-3xl text-base leading-relaxed text-muted-foreground"
                  >
                    {block.text}
                  </p>
                );
              }
              if (block.type === "subheading") {
                return (
                  <h3 key={index} className="mt-5 text-base font-semibold">
                    {block.text}
                  </h3>
                );
              }
              return (
                <ul
                  key={index}
                  className="mt-3 max-w-3xl list-disc space-y-2 pl-5 text-base leading-relaxed text-muted-foreground"
                >
                  {block.items.map((item) => (
                    <li key={item}>{item}</li>
                  ))}
                </ul>
              );
            })}
          </LandingSection>
        ))}

        <LandingSection id="faq" title="Questions about this guide">
          <FaqList faqs={guide.faqs} />
        </LandingSection>

        {guide.references && guide.references.length > 0 && (
          <LandingSection id="sources" title="Sources and references">
            <ul className="space-y-2 text-sm">
              {guide.references.map((reference) => (
                <li key={reference.url}>
                  <a
                    href={reference.url}
                    className="font-medium text-primary-strong underline-offset-4 hover:underline"
                    rel="noopener noreferrer"
                    target="_blank"
                  >
                    {reference.label}
                  </a>
                </li>
              ))}
            </ul>
          </LandingSection>
        )}

        <LandingSection id="related" title="Related reading">
          <ul className="space-y-2 text-sm">
            {guide.related.map((link) => (
              <li key={link.href}>
                <a
                  href={link.href}
                  className="font-medium text-primary-strong underline-offset-4 hover:underline"
                >
                  {link.label}
                </a>
              </li>
            ))}
          </ul>
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand
            title="Put the guide into practice in WorkZen HR"
            text="Start free for up to 10 employees, or book a demo to see employee records, attendance, leave and payroll in one workspace."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
