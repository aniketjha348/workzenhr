import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Integrations",
  description:
    "Connect WorkZenHR with your stack: mobile GPS punches, Razorpay webhooks, REST API under /api/v1 and CSV import/export.",
  path: "/integrations",
})

export default function Page() {
  return <AppRoot />
}
