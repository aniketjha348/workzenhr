"use client";

// WorkZen HR — dependency-free history router (path-based).
// The whole product ships as a single Next.js route (/) with three interfaces:
//   /            marketing site
//   /admin/*     platform administration
//   /app/*       tenant HRMS workspace
// In production, subdomains (admin.{domain}, {tenant}.{domain}) map onto these
// same app layers. A catch-all rewrite (next.config.ts) serves the app for any
// path, and legacy `#/...` URLs are migrated to paths on first load.

export { consumePendingScroll, navigate, parseHash, scrollToSection } from "./router-core.client";
export type { RouteInfo } from "./router-core.client";
export { useRoute } from "./router-history.client";
export { Link } from "./RouterLink.client";
