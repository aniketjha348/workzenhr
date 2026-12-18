import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { LEGAL_DOCUMENTS } from "@/modules/marketing/legal-content";
import { LegalDocumentView } from "@/modules/marketing/ui/LegalDocumentView";

export const metadata: Metadata = {
  title: LEGAL_DOCUMENTS.privacy.title,
  description: LEGAL_DOCUMENTS.privacy.summary,
  alternates: { canonical: "/privacy" },
  openGraph: {
    title: LEGAL_DOCUMENTS.privacy.title,
    description: LEGAL_DOCUMENTS.privacy.summary,
    url: `${SITE_URL}/privacy`,
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
    images: [SOCIAL_IMAGE],
  },
};

export default function PrivacyPage() {
  return <LegalDocumentView doc="privacy" />;
}
