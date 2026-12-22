import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { CompareHubView } from "@/modules/marketing/ui/landing/ComparisonViews";

export const metadata: Metadata = {
  title: "Compare WorkZen HR vs Keka, greytHR, HROne, Rippling & Frappe HR",
  description:
    "Honest side-by-side comparisons of WorkZen HR against Keka HR, greytHR, HROne, Rippling HR and Frappe HR — pricing, Indian statutory payroll, biometric sync, Hindi ESS and security.",
  alternates: { canonical: "/compare" },
  openGraph: {
    title: "Compare WorkZen HR vs Leading HRMS Platforms | WorkZen HR",
    description:
      "Compare pricing, Indian PF/ESI/PT/TDS payroll, biometric sync and tenant isolation across WorkZen HR, Keka, greytHR, HROne, Rippling and Frappe HR.",
    url: `${SITE_URL}/compare`,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

export default function ComparePage() {
  return <CompareHubView />;
}
