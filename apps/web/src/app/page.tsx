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
      url: "https://workzenhr.in",
      logo: "https://workzenhr.in/logo.svg",
      description:
        "WorkZenHR is an Indian HRMS and payroll platform with employee records, attendance, leave, EPF/ESI/PT/TDS payroll, recruitment and performance. Free for up to 10 employees.",
      contactPoint: {
        "@type": "ContactPoint",
        email: "support@workzenhr.in",
        contactType: "customer support",
        areaServed: "IN",
        availableLanguage: ["English", "Hindi"],
      },
      sameAs: [],
    },
    {
      "@type": "WebSite",
      name: "WorkZenHR",
      url: "https://workzenhr.in",
      inLanguage: "en-IN",
      potentialAction: {
        "@type": "SearchAction",
        target: "https://workzenhr.in/?q={search_term_string}",
        "query-input": "required name=search_term_string",
      },
    },
    {
      "@type": "SoftwareApplication",
      name: "WorkZenHR",
      applicationCategory: "BusinessApplication",
      operatingSystem: "Web, iOS, Android",
      offers: {
        "@type": "AggregateOffer",
        priceCurrency: "INR",
        lowPrice: "0",
        highPrice: "99",
        offerCount: "4",
      },
      description: "Indian HRMS and payroll SaaS with EPF, ESI, PT and TDS compliance. Starter free up to 10 employees; paid plans from ₹45 per employee per month.",
      featureList: "Employee records, Attendance, Leave, Payroll, Recruitment, Performance, Documents, Reports",
      screenshot: "https://workzenhr.in/brand/og-banner.png",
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
