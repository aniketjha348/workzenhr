import AppRoot from "@/components/hrms/app-root"
import { pageMetadata, safeJsonLd } from "@/lib/seo"
import { FAQS } from "@/lib/marketing-content"

export const metadata = pageMetadata({
  title: "FAQ",
  description:
    "Answers about WorkZenHR: multi-tenant isolation, Indian payroll compliance (EPF/ESI/PT/TDS), invitations, data export and pricing.",
  path: "/faq",
})

const faqJsonLd = {
  "@context": "https://schema.org",
  "@type": "FAQPage",
  mainEntity: FAQS.map((f) => ({
    "@type": "Question",
    name: f.q,
    acceptedAnswer: { "@type": "Answer", text: f.a },
  })),
}

export default function Page() {
  return (
    <>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: safeJsonLd(faqJsonLd) }} />
      <AppRoot initialSection="faq" />
    </>
  )
}
