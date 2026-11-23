import fs from "fs";
import path from "path";
import type { NextConfig } from "next";

const isMonorepo = fs.existsSync(path.resolve(process.cwd(), "../../package.json"));
const turbopackRoot = isMonorepo ? path.resolve(process.cwd(), "../..") : process.cwd();

const nextConfig: NextConfig = {
  turbopack: {
    root: turbopackRoot,
  },
  // Self-contained production server (`.next/standalone`) — the fastest
  // possible cold start when an autoscaler spins up new instances, because
  // the server boots from a minimal dependency graph without scanning the
  // full node_modules tree.
  output: "standalone",
  typescript: {
    ignoreBuildErrors: true,
  },
  reactStrictMode: false,
  // No floating dev-tools bubble overlapped on the page — keeps previews and
  // screenshots clean; irrelevant in production builds.
  devIndicators: false,
  poweredByHeader: false,
  experimental: {
    // Tree-shake barrel packages at compile time — cuts compile work and
    // client bundle size for lucide-react (icons), recharts (charts) and
    // date-fns (locales/utils) instead of bundling entire indexes.
    optimizePackageImports: ["lucide-react", "recharts", "date-fns"],
  },
  async headers() {
    return [
      {
        source: "/api/:path*",
        headers: [
          { key: "Access-Control-Allow-Origin", value: "*" },
          { key: "Access-Control-Allow-Methods", value: "GET,OPTIONS,PATCH,DELETE,POST,PUT" },
          { key: "Access-Control-Allow-Headers", value: "X-CSRF-Token, X-Requested-With, Accept, Accept-Version, Content-Length, Content-MD5, Content-Type, Date, X-Api-Version, Authorization, x-workzenhr-host, x-tenant-slug" },
        ],
      },
      {
        source: "/:path*",
        headers: [
          { key: "X-DNS-Prefetch-Control", value: "on" },
          { key: "X-Frame-Options", value: "SAMEORIGIN" },
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          { key: "Permissions-Policy", value: "camera=(self), microphone=(), geolocation=(self)" },
          { key: "X-XSS-Protection", value: "1; mode=block" },
          { key: "Content-Security-Policy", value: "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob: https:; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com https://cdn.jsdelivr.net; font-src 'self' data: https://fonts.gstatic.com; img-src 'self' data: blob: https:; connect-src 'self' http: https: ws: wss:;" },
        ],
      },
    ];
  },
};

export default nextConfig;
