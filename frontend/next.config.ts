import type { NextConfig } from "next";
import bundleAnalyzer from "@next/bundle-analyzer";
import { SPA_REWRITE_SOURCE } from "./src/shared/constants/spa-routes";

// Content-Security-Policy (deploy/Caddyfile intentionally leaves CSP to the
// Next.js response headers so this stays the single policy source).
// 'unsafe-inline' is required for the inline Next.js scripts/styles this SPA
// emits without nonces; fonts are self-hosted by next/font at build time.
// 'unsafe-eval' is added in development only: React/Turbopack use eval for
// debugging features (callstack reconstruction). Production never needs it.
const SCRIPT_SRC =
  process.env.NODE_ENV === "production"
    ? "script-src 'self' 'unsafe-inline' https://static.cloudflareinsights.com"
    : "script-src 'self' 'unsafe-inline' 'unsafe-eval' https://static.cloudflareinsights.com";
const CSP = `default-src 'self'; ${SCRIPT_SRC}; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self' https://cloudflareinsights.com; frame-ancestors 'none'; base-uri 'self'; form-action 'self'`;

const nextConfig: NextConfig = {
  output: "standalone",
  // Cache Components checkpoint (Phase 1): enables PPR/use-cache model +
  // React <Activity> state preservation on navigations. SPA entry segment
  // opts out via `instant = false` (page.tsx/layout.tsx) until the app is
  // de-clientified into real routes. Do NOT add partialPrefetching here —
  // that is a separate adoption step (requires this flag, not vice versa).
  cacheComponents: true,
  // Explicit checkpoint choice: Partial Prefetching adoption is a separate
  // later step (needs real routes/prefetchable shells). Unset = false +
  // warning; setting false documents the decision and silences it.
  partialPrefetching: false,
  poweredByHeader: false,
  // StrictMode double-invokes effects in development only; it surfaces
  // impure-render/effect bugs locally and has no production cost. (Was
  // disabled — AUDIT L9.)
  reactStrictMode: true,
  // Turbopack infers its workspace root from lockfiles/package.json; on this
  // machine that inference resolves to src/app and then fails to find
  // next/package.json. Pin the root to the project directory explicitly.
  turbopack: {
    root: process.cwd(),
  },
  experimental: {
    // lucide-react / date-fns / recharts are optimized by default in
    // Next 16.5 (see bundled optimizePackageImports docs); list only the
    // remaining barrel-heavy packages this app actually imports.
    optimizePackageImports: [
      "@radix-ui/react-accordion",
      "@radix-ui/react-alert-dialog",
      "@radix-ui/react-dialog",
      "@radix-ui/react-dropdown-menu",
      "@radix-ui/react-label",
      "@radix-ui/react-popover",
      "@radix-ui/react-progress",
      "@radix-ui/react-radio-group",
      "@radix-ui/react-select",
      "@radix-ui/react-slot",
      "@radix-ui/react-switch",
      "@radix-ui/react-tabs",
      "@radix-ui/react-tooltip",
      "framer-motion",
    ],
  },
  webpack: (config) => {
    // BullMQ optionally require()s @valkey/valkey-glide (only for Valkey
    // connections, inside try/catch) — we use ioredis, so alias the missing
    // optional package to an empty module instead of installing it.
    // unzipper 0.12.x (forced via package.json overrides for GHSA-2756-j7rr-9464)
    // optionally requires @aws-sdk/client-s3 for its S3 opener, which exceljs
    // never uses — same empty-module treatment.
    config.resolve.alias = {
      ...config.resolve.alias,
      "@valkey/valkey-glide": false,
      "@aws-sdk/client-s3": false,
    };
    return config;
  },
  async headers() {
    // Mirrored in deploy/Caddyfile. These must hold even when the app is
    // exposed directly (no Caddy) — HSTS only in production over HTTPS.
    const headers = [
      { key: "Content-Security-Policy", value: CSP },
      { key: "X-Content-Type-Options", value: "nosniff" },
      { key: "X-Frame-Options", value: "DENY" },
      { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
      { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=()" },
      { key: "X-XSS-Protection", value: "0" },
    ];
    if (process.env.NODE_ENV === "production") {
      headers.push({
        key: "Strict-Transport-Security",
        value: "max-age=31536000; includeSubDomains",
      });
    }
    const entries = [
      { source: "/:path*", headers },
    ];
    if (process.env.NODE_ENV === "production") {
      // Hashed build statics are immutable per deploy — long-cache them
      // explicitly instead of relying on framework/Caddy defaults.
      // Production-only: Next warns custom Cache-Control on dev statics
      // can break HMR/turbopack dev behavior.
      entries.unshift({
        source: "/_next/static/:path*",
        headers: [
          { key: "Cache-Control", value: "public, max-age=31536000, immutable" },
        ],
      });
    }
    return entries;
  },
  async rewrites() {
    // Direct-port proxy (Wave E wiring): when BACKEND_URL was present at
    // BUILD time (rewrites are baked into routes-manifest for standalone —
    // a runtime env change has no effect), proxy /api/* to the Java API so
    // the frontend container on :3000 works standalone. Via Caddy :80 this
    // rule is unused (Caddy's handle /api/* intercepts first), and it is
    // inert when BACKEND_URL is unset (local `next dev` without backend:
    // unchanged SPA-only behavior). Trailing slashes are stripped so
    // BACKEND_URL=http://backend:8080/ does not yield a //api path.
    const backendUrl = process.env.BACKEND_URL?.trim().replace(/\/+$/, "");
    return {
      beforeFiles: backendUrl
        ? [
            {
              source: "/api/:path*",
              destination: `${backendUrl}/api/:path*`,
            },
          ]
        : [],
      // SPA entry parity with path-based hosts: any known client-app path
      // serves the internal /spa route while the browser URL remains the
      // original path, so acme.example.com/login or
      // platform.example.com/tenants work without a hash. The marketing
      // homepage remains a separate server-rendered filesystem route.
      //
      // afterFiles (not the plain-array beforeFiles form): filesystem
      // routes and public files must resolve FIRST — sitemap.xml,
      // robots.txt, opengraph-image, /logo.svg, /favicon.ico — otherwise
      // the catch-all serves the HTML shell for them. API routes were
      // already protected by the negative lookahead; afterFiles keeps
      // that property and also un-shadows the metadata routes.
      // Soft-404 fix: the catch-all is now an allowlist of first segments
      // the client router understands (src/shared/constants/spa-routes.ts union of core
      // + marketing anchors + tenant-stripped + platform-only segments).
      // Unknown paths (/garbage-path, /wp-login.php) fall through to the
      // real HTTP 404 (not-found.tsx). Filesystem routes (api, sitemap,
      // robots, images, public files) still resolve first via afterFiles.
      // Rollback = restore the previous negative-lookahead source line.
      afterFiles: [{ source: SPA_REWRITE_SOURCE, destination: "/spa" }],
    };
  },
};

// Webpack bundle report on demand: ANALYZE=true bun run build opens the
// analyzer (this app builds with --webpack; Turbopack's `next analyze` does
// not apply). Disabled otherwise, so normal builds are unchanged.
const withBundleAnalyzer = bundleAnalyzer({ enabled: process.env.ANALYZE === "true" });

export default withBundleAnalyzer(nextConfig);
