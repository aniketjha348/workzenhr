import { NextResponse, type NextRequest } from "next/server";
import { parseHostTopology } from "@/shared/tenant/host-topology";

// The apex marketing homepage is a server-rendered document. Tenant,
// platform and local development roots still need the client application.
// Rewrite only "/" before the App Router resolves the filesystem page; the
// browser URL remains "/" and the internal /spa page is marked noindex.
//
// Read the hostname from the Host header: Next's standalone server builds
// `request.nextUrl` from the server's own bind host (`localhost:<port>`) in
// middleware/proxy rather than the incoming Host header, so nextUrl.hostname
// would misclassify every production host as local and rewrite the marketing
// homepage to /spa.
export function proxy(request: NextRequest) {
  const host =
    request.headers.get("host")?.trim() || request.nextUrl.hostname;
  const topology = parseHostTopology(
    host,
    process.env.NEXT_PUBLIC_BASE_DOMAIN ?? "workzenhr.in",
  );

  if (topology.surface === "marketing") {
    return NextResponse.next();
  }

  const spaUrl = request.nextUrl.clone();
  spaUrl.pathname = "/spa";
  return NextResponse.rewrite(spaUrl);
}

export const config = {
  matcher: ["/"],
};
