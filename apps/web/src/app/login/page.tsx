import AppRoot from "@/components/hrms/app-root"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Sign in",
  description: "Sign in to your WorkZenHR workspace with password or auto-detected email/SMS OTP.",
  path: "/login",
  noIndex: true,
})

export default function Page() {
  return <AppRoot initialSection="finder" />
}
