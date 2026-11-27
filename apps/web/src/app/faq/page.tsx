import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "FAQ",
  description:
    "Answers about WorkZenHR: multi-tenant isolation, Indian payroll compliance (EPF/ESI/PT/TDS), employee self-service and getting started.",
  path: "/faq",
  noIndex: true,
})

export default function Page() {
  return <AppRoot initialSection="faq" />
}
