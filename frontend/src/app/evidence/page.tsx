import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import {
  BRAND,
  SOCIAL_IMAGE,
  EVIDENCE_LIMITS,
  EVIDENCE_SECTIONS,
  brandWebPageJsonLd,
} from "@/modules/marketing/brand-entity";
import {
  BreadcrumbJsonLd,
  CtaBand,
  LandingSection,
  LandingShell,
  PageWrap,
} from "@/modules/marketing/ui/landing/LandingSections";

const TITLE = "WorkZen HR Product Evidence — Features, Scope and Limits";
const DESCRIPTION =
  "What WorkZen HR actually does today: HR records, attendance, work from home, Indian statutory payroll scope, tenant isolation, audit and data export — with stated limits and no unsupported claims.";

export const metadata: Metadata = {
  title: TITLE,
  description: DESCRIPTION,
  alternates: { canonical: "/evidence" },
  openGraph: {
    title: TITLE,
    description: DESCRIPTION,
    url: `${SITE_URL}/evidence`,
    images: [SOCIAL_IMAGE],
    siteName: BRAND.name,
    locale: "en_IN",
    type: "website",
  },
};

export default function EvidencePage() {
  const jsonLd = brandWebPageJsonLd({
    path: "/evidence",
    name: TITLE,
    description: DESCRIPTION,
    type: "WebPage",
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
            { name: "Product evidence", path: "/evidence" },
          ]}
        />
        <div className="pb-4 pt-12 sm:pt-16">
          <h1 className="max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            WorkZen HR product evidence
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            A factual record of what WorkZen HR does in the current release, what Indian payroll
            scope covers, which security controls are implemented and what we deliberately do not
            claim.
          </p>
          <p className="mt-4 max-w-2xl text-sm text-muted-foreground">
            Related pages:{" "}
            <a href="/hrms-software" className="font-medium text-primary-strong underline-offset-4 hover:underline">
              HRMS software in India
            </a>
            ,{" "}
            <a href="/payroll-software-india" className="font-medium text-primary-strong underline-offset-4 hover:underline">
              payroll software in India
            </a>
            ,{" "}
            <a href="/security" className="font-medium text-primary-strong underline-offset-4 hover:underline">
              security
            </a>{" "}
            and{" "}
            <a href="/pricing" className="font-medium text-primary-strong underline-offset-4 hover:underline">
              pricing
            </a>
            .
          </p>
        </div>

        {EVIDENCE_SECTIONS.map((section) => (
          <LandingSection key={section.heading} title={section.heading} intro={section.intro}>
            <div className="grid gap-4 sm:grid-cols-2">
              {section.items.map((item) => (
                <div key={item.title} className="rounded-lg border bg-card p-5">
                  <h3 className="text-sm font-semibold">{item.title}</h3>
                  <p className="mt-2 text-sm leading-relaxed text-muted-foreground">{item.detail}</p>
                </div>
              ))}
            </div>
          </LandingSection>
        ))}

        <LandingSection id="limits" title="Limits and what we do not claim">
          <ul className="max-w-3xl list-disc space-y-2 pl-5 text-sm leading-relaxed text-muted-foreground">
            {EVIDENCE_LIMITS.map((limit) => (
              <li key={limit}>{limit}</li>
            ))}
          </ul>
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand
            title="Have a question this page does not answer?"
            text="Ask us directly at support@workzenhr.in, or book a demo to see the workspace with your own workflow."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
