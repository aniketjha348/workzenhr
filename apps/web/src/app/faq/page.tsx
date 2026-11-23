import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "FAQ",
  description:
    "Answers about WorkZenHR: multi-tenant isolation, Indian payroll compliance (EPF/ESI/PT/TDS), invitations, data export and pricing.",
  path: "/faq",
})

export default function Page() {
  return <AppRoot />
}
