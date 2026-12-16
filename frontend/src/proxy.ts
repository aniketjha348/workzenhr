import { NextRequest, NextResponse } from "next/server";
import { parseHostTopology } from "@/shared/tenant/host-topology";

// The apex marketing homepage is a server-rendered document. Tenant,
// platform and local development roots still need the client application.
// Rewrite only "/" before the App Router resolves the filesystem page; the
// browser URL remains "/" and the internal /spa page is marked noindex.
export function proxy(request: NextRequest) {
  const host =
    request.headers.get("x-forwarded-host") ??
    request.headers.get("host") ??
    request.nextUrl.hostname;
  const topology = parseHostTopology(
    host,
    process.env.NEXT_PUBLIC_BASE_DOMAIN ?? "workzenhr.in",
  );

  if (topology.surface === "marketing") {
    return NextResponse.next();
  }

  return NextResponse.rewrite(new URL("/spa", request.url));
}

export const config = {
  matcher: ["/"],
};
