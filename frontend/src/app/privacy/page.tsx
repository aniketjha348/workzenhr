import type { Metadata } from "next";
import { LEGAL_DOCUMENTS } from "@/modules/marketing/legal-content";
import { LegalDocumentView } from "@/modules/marketing/ui/LegalDocumentView";

export const metadata: Metadata = {
  title: LEGAL_DOCUMENTS.privacy.title,
  description: LEGAL_DOCUMENTS.privacy.summary,
  alternates: { canonical: "/privacy" },
};

export default function PrivacyPage() {
  return <LegalDocumentView doc="privacy" />;
}
