import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import {
  ABOUT_FACTS,
  ABOUT_SECTIONS,
  BRAND,
  SOCIAL_IMAGE,
  brandWebPageJsonLd,
} from "@/modules/marketing/brand-entity";
import {
  BreadcrumbJsonLd,
  CtaBand,
  LandingSection,
  LandingShell,
  PageWrap,
} from "@/modules/marketing/ui/landing/LandingSections";

const TITLE = "About WorkZen HR — HRMS Software Company in India";
const DESCRIPTION =
  "WorkZen HR is cloud HRMS software built for Indian companies — who we are, how we build for India, what we publish and our official domain and brand identity.";

export const metadata: Metadata = {
  title: TITLE,
  description: DESCRIPTION,
  alternates: { canonical: "/about" },
  openGraph: {
    title: "About WorkZen HR",
    description: DESCRIPTION,
    url: `${SITE_URL}/about`,
    images: [SOCIAL_IMAGE],
    siteName: BRAND.name,
    locale: "en_IN",
    type: "website",
  },
};

export default function AboutPage() {
  const jsonLd = brandWebPageJsonLd({
    path: "/about",
    name: TITLE,
    description: DESCRIPTION,
    type: "AboutPage",
  });
  return (
    <LandingShell>
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{ __html: JSON.stringify(jsonLd) }}
      />
      <PageWrap>
        <BreadcrumbJsonLd
          trail={[
            { name: "Home", path: "/" },
            { name: "About", path: "/about" },
          ]}
        />
        <div className="pb-4 pt-12 sm:pt-16">
          <h1 className="max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            About WorkZen HR
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            WorkZen HR ({BRAND.alternateName}) is cloud HRMS software built for Indian companies.
            This page states who we are, how we build for India and how to verify the official
            WorkZen HR brand — without unverified claims.
          </p>
        </div>

        <LandingSection id="facts" title="Company and product facts">
          <dl className="grid gap-4 rounded-lg border bg-card p-5 sm:grid-cols-2">
            {ABOUT_FACTS.map((fact) => (
              <div key={fact.label}>
                <dt className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
                  {fact.label}
                </dt>
                <dd className="mt-1 text-sm font-medium">{fact.value}</dd>
              </div>
            ))}
          </dl>
        </LandingSection>

        {ABOUT_SECTIONS.map((section) => (
          <LandingSection key={section.heading} title={section.heading}>
            <div className="max-w-3xl space-y-4">
              {section.body.map((paragraph) => (
                <p key={paragraph} className="text-base leading-relaxed text-muted-foreground">
                  {paragraph}
                </p>
              ))}
            </div>
          </LandingSection>
        ))}

        <div className="pb-16 pt-4">
          <CtaBand
            title="See the product for yourself"
            text="Read the product evidence page for current functionality, or create an isolated workspace on the free plan for up to 10 employees."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
