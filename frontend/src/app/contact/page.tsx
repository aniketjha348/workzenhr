import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import {
  BRAND,
  SOCIAL_IMAGE,
  CONTACT_CHANNELS,
  CONTACT_PAGE_FAQ,
  brandWebPageJsonLd,
} from "@/modules/marketing/brand-entity";
import {
  BreadcrumbJsonLd,
  FaqList,
  LandingSection,
  LandingShell,
  PageWrap,
} from "@/modules/marketing/ui/landing/LandingSections";

const TITLE = "Contact WorkZen HR — Support, Demo and Onboarding";
const DESCRIPTION =
  "Contact WorkZen HR: official support email support@workzenhr.in, book a product demo, start a free workspace or read the data processing agreement.";

export const metadata: Metadata = {
  title: TITLE,
  description: DESCRIPTION,
  alternates: { canonical: "/contact" },
  openGraph: {
    title: TITLE,
    description: DESCRIPTION,
    url: `${SITE_URL}/contact`,
    images: [SOCIAL_IMAGE],
    siteName: BRAND.name,
    locale: "en_IN",
    type: "website",
  },
};

export default function ContactPage() {
  const jsonLd = brandWebPageJsonLd({
    path: "/contact",
    name: TITLE,
    description: DESCRIPTION,
    type: "ContactPage",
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
            { name: "Contact", path: "/contact" },
          ]}
        />
        <div className="pb-4 pt-12 sm:pt-16">
          <h1 className="max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            Contact WorkZen HR
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            WorkZen HR is operated at workzenhr.in. Use the channels below for support, sales,
            onboarding and data requests.
          </p>
        </div>

        <LandingSection id="channels" title="Official contact channels">
          <div className="grid gap-4 sm:grid-cols-2">
            {CONTACT_CHANNELS.map((channel) => (
              <div key={channel.title} className="rounded-lg border bg-card p-5">
                <h3 className="text-base font-semibold">{channel.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-muted-foreground">
                  {channel.description}
                </p>
                <a
                  href={channel.href}
                  className="mt-4 inline-flex text-sm font-medium text-primary-strong underline-offset-4 hover:underline"
                >
                  {channel.actionLabel}
                </a>
              </div>
            ))}
          </div>
        </LandingSection>

        <LandingSection id="contact-faq" title="Contact questions">
          <FaqList faqs={CONTACT_PAGE_FAQ} />
        </LandingSection>
      </PageWrap>
    </LandingShell>
  );
}
