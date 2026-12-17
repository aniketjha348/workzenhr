import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { LEGAL_DOCUMENTS } from "@/modules/marketing/legal-content";
import { LegalDocumentView } from "@/modules/marketing/ui/LegalDocumentView";

export const metadata: Metadata = {
  title: LEGAL_DOCUMENTS.terms.title,
  description: LEGAL_DOCUMENTS.terms.summary,
  alternates: { canonical: "/terms" },
  openGraph: {
    title: LEGAL_DOCUMENTS.terms.title,
    description: LEGAL_DOCUMENTS.terms.summary,
    url: `${SITE_URL}/terms`,
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
    images: [SOCIAL_IMAGE],
  },
};

export default function TermsPage() {
  return <LegalDocumentView doc="terms" />;
}
