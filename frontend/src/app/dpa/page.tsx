import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { LEGAL_DOCUMENTS } from "@/modules/marketing/legal-content";
import { LegalDocumentView } from "@/modules/marketing/ui/LegalDocumentView";

export const metadata: Metadata = {
  title: LEGAL_DOCUMENTS.dpa.title,
  description: LEGAL_DOCUMENTS.dpa.summary,
  alternates: { canonical: "/dpa" },
  openGraph: {
    title: LEGAL_DOCUMENTS.dpa.title,
    description: LEGAL_DOCUMENTS.dpa.summary,
    url: `${SITE_URL}/dpa`,
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
    images: [SOCIAL_IMAGE],
  },
};

export default function DpaPage() {
  return <LegalDocumentView doc="dpa" />;
}
