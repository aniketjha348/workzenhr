import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Features",
  description:
    "Every HR module in one login: employee records, org chart, attendance, leave, Indian payroll, recruitment ATS, performance, documents and reports.",
  path: "/features",
  noIndex: true,
})

export default function Page() {
  return <AppRoot initialSection="features" />
}
