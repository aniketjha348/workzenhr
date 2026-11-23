import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Create your workspace",
  description: "Start free with core HR for up to 10 employees, or trial the full product for 14 days. No credit card required.",
  path: "/signup",
  noIndex: true,
})

export default function Page() {
  return <AppRoot />
}
