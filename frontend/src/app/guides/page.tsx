import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { GuidesIndexView } from "@/modules/marketing/ui/landing/GuideViews";

export const metadata: Metadata = {
  title: "WorkZen HR Guides — HR, Attendance and Indian Payroll",
  description:
    "Practical guides for Indian employers: HRMS vs spreadsheets, choosing an HRMS for 10–100 employees, biometric attendance integration, monthly payroll checklist, PF/ESI/PT/TDS and total cost.",
  alternates: { canonical: "/guides" },
  openGraph: {
    title: "WorkZen HR Guides | HR, Attendance and Payroll in India",
    description:
      "Original, practical guides on choosing an HRMS, biometric attendance, monthly Indian payroll and statutory deductions.",
    url: `${SITE_URL}/guides`,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

export default function GuidesPage() {
  return <GuidesIndexView />;
}
