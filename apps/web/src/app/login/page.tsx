import { headers } from "next/headers"
import { notFound } from "next/navigation"
import AppRoot from "@/components/hrms/app-root"
import { classifyHost, HOST_HEADER } from "@/lib/host"
import { pageMetadata } from "@/lib/seo"

export const metadata = pageMetadata({
  title: "Sign in",
  description: "Sign in to your WorkZenHR workspace with password or auto-detected email/SMS OTP.",
  path: "/login",
  noIndex: true,
})

export default async function Page() {
  const h = await headers()
  const host = h.get(HOST_HEADER) ?? h.get("host") ?? undefined
  const { kind } = classifyHost(host)
  if (kind !== "admin" && kind !== "tenant") {
    notFound()
  }
  return <AppRoot initialSection="login" serverHost={host} />
}
