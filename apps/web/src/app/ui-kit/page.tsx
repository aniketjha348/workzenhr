import type { Metadata } from "next"
import { UiKitPreview } from "./ui-kit-preview"

export const metadata: Metadata = {
  title: "UI Kit",
  description: "WorkZenHR canonical UI primitives and design tokens.",
  robots: { index: false, follow: false },
}

export default function UiKitPage() {
  return <UiKitPreview />
}
