import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { requireLandingPage } from "@/modules/marketing/content/landing-pages";
import { LandingPageView } from "@/modules/marketing/ui/landing/LandingPageView";

const content = requireLandingPage("employee-self-service-software");

export const metadata: Metadata = {
  title: content.metaTitle,
  description: content.metaDescription,
  alternates: { canonical: "/employee-self-service-software" },
  openGraph: {
    title: content.ogTitle,
    description: content.ogDescription,
    url: `${SITE_URL}/employee-self-service-software`,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

export default function EmployeeSelfServiceSoftwarePage() {
  return <LandingPageView page={content} />;
}
