import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Create your workspace",
  description: "Start free with core HR for up to 10 employees. No credit card required. Upgrade only when you need payroll or advanced modules.",
  path: "/signup",
  noIndex: true,
})

export default function Page() {
  return <AppRoot />
}
