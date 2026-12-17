import type { Metadata } from "next";
import AppRoot from "@/components/layout/AppRoot";

// Internal destination for the path-based product SPA rewrite. The browser
// URL remains the original application path (for example /app or /login),
// which the client router reads after hydration. This route is not a public
// landing page and must never be indexed.
export const metadata: Metadata = {
  title: "WorkZen HR Workspace",
  robots: { index: false, follow: false },
};

export const instant = false;

export default function SpaEntry() {
  return <AppRoot />;
}
