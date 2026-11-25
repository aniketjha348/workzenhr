import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Indian payroll compliance",
  description:
    "EPF, ESI, professional tax and TDS as versioned, effective-dated rule sets. Every payslip traces to the exact rule version that produced it.",
  path: "/compliance",
})

export default function Page() {
  return <AppRoot initialSection="compliance" />
}
