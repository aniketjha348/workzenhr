import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Industries",
  description:
    "WorkZenHR for technology, manufacturing, retail and professional services — shift rosters, bulk hiring, contractor tracking and state-wise statutory payroll.",
  path: "/industries",
})

export default function Page() {
  return <AppRoot />
}
