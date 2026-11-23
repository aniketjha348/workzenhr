import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Product",
  description:
    "A live command center for your organization: attendance as it happens, one-click payroll runs and approvals that follow your org chart.",
  path: "/product",
})

export default function Page() {
  return <AppRoot />
}
