import { NextResponse, type NextRequest } from "next/server";
import { BASE_DOMAIN } from "@/config/base-domain";
import { parseHostTopology } from "@/shared/tenant/host-topology";
import { buildCsp, createNonce } from "@/shared/security/csp";

// Runs on every document request: keeps the host-topology routing below and
// attaches a fresh nonce-based Content-Security-Policy (#23). The nonce is
// added to the forwarded request headers (so Next.js applies it to its own
// scripts and the root layout can reuse it for inline JSON-LD) and to the
// response headers (so the browser enforces the policy).
//
// The apex marketing homepage is a server-rendered document. Tenant,
// platform and local development roots still need the client application.
// Rewrite only "/" on non-marketing hosts before the App Router resolves the
// filesystem page; the browser URL remains "/" and the internal /spa page is
// marked noindex.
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
    BASE_DOMAIN,
  );

  const nonce = createNonce();
  const csp = buildCsp(nonce, { isDev: process.env.NODE_ENV === "development" });

  const requestHeaders = new Headers(request.headers);
  requestHeaders.set("x-nonce", nonce);
  requestHeaders.set("Content-Security-Policy", csp);

  const rewriteRootToSpa =
    topology.surface !== "marketing" && request.nextUrl.pathname === "/";

  let response: NextResponse;
  if (rewriteRootToSpa) {
    const spaUrl = request.nextUrl.clone();
    spaUrl.pathname = "/spa";
    response = NextResponse.rewrite(spaUrl, { request: { headers: requestHeaders } });
  } else {
    response = NextResponse.next({ request: { headers: requestHeaders } });
  }
  response.headers.set("Content-Security-Policy", csp);
  return response;
}

export const config = {
  // Every document/file path except API proxies, the AI insight route handler
  // (a JSON POST endpoint with its own server-side auth gate; no document CSP
  // or root rewrite applies) and immutable build assets.
  matcher: ["/((?!api/|ai/insights|_next/static|_next/image).*)"],
};
