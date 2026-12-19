import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { requireLandingPage } from "@/modules/marketing/content/landing-pages";
import { LandingPageView } from "@/modules/marketing/ui/landing/LandingPageView";

const content = requireLandingPage("hrms-for-small-business-india");

export const metadata: Metadata = {
  title: content.metaTitle,
  description: content.metaDescription,
  alternates: { canonical: "/hrms-for-small-business-india" },
  openGraph: {
    title: content.ogTitle,
    description: content.ogDescription,
    url: `${SITE_URL}/hrms-for-small-business-india`,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

export default function HrmsForSmallBusinessIndiaPage() {
  return <LandingPageView page={content} />;
}
