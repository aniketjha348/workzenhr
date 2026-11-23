import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Find your workspace",
  description: "Sign in to your organization's WorkZenHR workspace.",
  path: "/finder",
  noIndex: true,
})

export default function Page() {
  return <AppRoot />
}
