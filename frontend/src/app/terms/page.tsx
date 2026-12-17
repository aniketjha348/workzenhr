import type { Metadata } from "next";
import { LEGAL_DOCUMENTS } from "@/modules/marketing/legal-content";
import { LegalDocumentView } from "@/modules/marketing/ui/LegalDocumentView";

export const metadata: Metadata = {
  title: LEGAL_DOCUMENTS.terms.title,
  description: LEGAL_DOCUMENTS.terms.summary,
  alternates: { canonical: "/terms" },
};

export default function TermsPage() {
  return <LegalDocumentView doc="terms" />;
}
