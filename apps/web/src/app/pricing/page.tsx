import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Pricing — pay per module, per employee",
  description:
    "Free core HR for up to 10 employees. Professional ₹45, Business ₹75, Enterprise ₹99 per employee/month — each plan a transparent bundle of priced modules.",
  path: "/pricing",
})

export default function Page() {
  return <AppRoot />
}
