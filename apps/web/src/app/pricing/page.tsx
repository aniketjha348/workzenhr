import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Pricing — pay per module, per employee",
  description:
    "Free core HR forever for up to 10 employees. Professional ₹45, Business ₹75 per employee/month. Annual billing gives two months free. No setup fee.",
  path: "/pricing",
  noIndex: true,
})

export default function Page() {
  return <AppRoot initialSection="pricing" />
}
