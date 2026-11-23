import AppRoot from "@/components/hrms/app-root"
import type { Metadata } from "next"
import { FAQS } from "@/lib/marketing-content"

export const metadata: Metadata = {
  title: { absolute: "WorkZenHR — HR and payroll for Indian organizations" },
  alternates: { canonical: "/" },
}

// Structured data (Organization + WebSite + FAQPage) — rendered server-side
// so crawlers receive the full JSON-LD with the initial HTML.
const jsonLd = {
  "@context": "https://schema.org",
  "@graph": [
    {
      "@type": "Organization",
      name: "WorkZenHR",
      description:
        "Multi-tenant HRMS SaaS platform for employees, attendance, leave, Indian payroll (EPF/ESI/PT/TDS), recruitment and performance — with organization-level isolation.",
      logo: "/logo.svg",
    },
    {
      "@type": "WebSite",
      name: "WorkZenHR",
      inLanguage: "en",
    },
    {
      "@type": "FAQPage",
      mainEntity: FAQS.map((f) => ({
        "@type": "Question",
        name: f.q,
        acceptedAnswer: { "@type": "Answer", text: f.a },
      })),
    },
  ],
}

export default function Home() {
  return (
    <>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: JSON.stringify(jsonLd) }} />
      <AppRoot />
    </>
  )
}
