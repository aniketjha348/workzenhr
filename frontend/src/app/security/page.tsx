import type { Metadata } from "next";
import { LEGAL_DOCUMENTS } from "@/modules/marketing/legal-content";
import { LegalDocumentView } from "@/modules/marketing/ui/LegalDocumentView";

export const metadata: Metadata = {
  title: LEGAL_DOCUMENTS.security.title,
  description: LEGAL_DOCUMENTS.security.summary,
  alternates: { canonical: "/security" },
};

export default function SecurityPage() {
  return <LegalDocumentView doc="security" />;
}
