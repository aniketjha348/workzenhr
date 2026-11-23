import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "WorkZenHR vs alternatives — Indian HRMS comparison",
  description:
    "Compare WorkZenHR with Keka, greytHR, Zoho People, Darwinbox and others. Module-based pricing, Indian payroll compliance, multi-tenant isolation. Free Starter plan.",
  path: "/compare",
})

export default function Page() {
  return <AppRoot />
}
