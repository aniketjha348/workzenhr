import AppRoot from "@/components/layout/AppRoot";

// Cache Components checkpoint: this SPA shell is a client app (Splash gate
// + custom router) with no server-rendered content to prerender. Opt the
// segment out of instant-navigation validation per bundled docs
// (app/api-reference/file-conventions/route-segment-config/instant.md).
export const instant = false;

export default function Home() {
  return <AppRoot />;
}
