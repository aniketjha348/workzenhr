import type { Metadata } from "next";
import { LEGAL_DOCUMENTS } from "@/modules/marketing/legal-content";
import { LegalDocumentView } from "@/modules/marketing/ui/LegalDocumentView";

export const metadata: Metadata = {
  title: LEGAL_DOCUMENTS.dpa.title,
  description: LEGAL_DOCUMENTS.dpa.summary,
  alternates: { canonical: "/dpa" },
};

export default function DpaPage() {
  return <LegalDocumentView doc="dpa" />;
}
