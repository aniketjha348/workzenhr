import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

// /solutions is a marketing alias of /industries; canonical points there.
export const metadata = pageMetadata({
  title: "Solutions by industry",
  description:
    "HR and payroll solutions for technology, manufacturing, retail and professional services teams in India.",
  path: "/industries",
})

export default function Page() {
  return <AppRoot />
}
