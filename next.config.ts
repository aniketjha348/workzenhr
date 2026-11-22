import type { NextConfig } from "next";

const nextConfig: NextConfig = {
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
};

export default nextConfig;
