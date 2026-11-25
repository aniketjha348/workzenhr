import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Find your workspace",
  description: "Locate your organization's dedicated WorkZenHR workspace to sign in.",
  path: "/finder",
})

export default function Page() {
  return <AppRoot initialSection="finder" />
}
