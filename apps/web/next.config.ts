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
  // nodemailer loads transports dynamically, so keep it a runtime dependency
  // instead of letting the server bundle rewrite its requires.
  serverExternalPackages: ["nodemailer"],
  typescript: {
    ignoreBuildErrors: false,
  },
  reactStrictMode: true,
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
    const isDev = process.env.NODE_ENV === "development"
    const csp = [
      // Fallback stays first-party only; script/style/img widen deliberately.
      "default-src 'self'",
      `script-src 'self' 'unsafe-inline'${isDev ? " 'unsafe-eval'" : ""} https: blob:`,
      "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
      "font-src 'self' data: https://fonts.gstatic.com",
      "img-src 'self' data: blob: https:",
      `connect-src 'self' ${isDev ? "http: https: ws: wss:" : "https: wss:"}`,
      "frame-src 'self' https://api.razorpay.com https://checkout.razorpay.com",
      "object-src 'none'",
      "base-uri 'self'",
      "form-action 'self'",
      "frame-ancestors 'self'",
      ...(isDev ? [] : ["upgrade-insecure-requests"]),
    ].join("; ")
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-DNS-Prefetch-Control", value: "on" },
          { key: "X-Frame-Options", value: "SAMEORIGIN" },
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          { key: "Permissions-Policy", value: "camera=(self), microphone=(), geolocation=(self)" },
          { key: "X-XSS-Protection", value: "0" },
          ...(isDev ? [] : [{ key: "Strict-Transport-Security", value: "max-age=31536000; includeSubDomains; preload" }]),
          { key: "Content-Security-Policy", value: csp },
        ],
      },
    ];
  },
};

export default nextConfig;
