// WorkZen HR — valid first-path-segments of the client SPA router.
//
// The whole product ships as one Next.js route (/) plus a catch-all rewrite
// (next.config.ts afterFiles). The rewrite must ONLY serve the shell for
// paths the client router understands; everything else gets a real HTTP 404
// (root not-found.tsx + noindex) instead of a soft-404 200.
//
// The union is deliberately the SUM of every surface's first segments:
//   core:     app, admin, login, forgot-password, reset-password, signup,
//             demo, careers (legal routes /privacy, /terms, /security, /dpa
//             are dedicated server-rendered app routes, not SPA rewrites;
//             the two password screens are linked from email and must
//             survive a direct load)
//   anchors:  marketing home section ids actually mounted by MarketingHome
//             (features, product, pricing, faq, resources, solutions) —
//             `industries` and `integrations` are nested inside the mounted
//             Solutions section (id="solutions"), so paths to them still
//             404 for real.
//   tenant:   the 26 stripped workspace sections (acme.example.com/employees
//             reaches us with NO /app prefix — excluding these would 404
//             every subdomain deep link). Keep in sync with TenantRoutes.
//   platform: 7 platform-only sections (dashboard/settings are shared with
//             the tenant list above).
// Keep this in sync with: tenant-app.tsx TenantRoutes cases, platform-app.tsx
// section switch, app-root.tsx dispatch, marketing-app.tsx anchors.
export const SPA_CORE_SEGMENTS = [
  "app",
  "admin",
  "login",
  "forgot-password",
  "reset-password",
  "verify-email",
  "signup",
  "demo",
  "careers",
] as const;

export const MARKETING_ANCHOR_IDS = ["features", "product", "pricing", "faq", "resources", "solutions"] as const;

export const TENANT_SEGMENTS = [
  "dashboard",
  "ess",
  "employees",
  "id-cards",
  "organization",
  "lifecycle",
  "attendance",
  "leave",
  "payroll",
  "expenses",
  "recruitment",
  "performance",
  "announcements",
  "feed",
  "surveys",
  "inbox",
  "documents",
  "assets",
  "letters",
  "helpdesk",
  "polls",
  "notifications",
  "approvals",
  "reports",
  "settings",
  "billing",
  "account",
  "integrations",
  "ui-kit",
] as const;

export const PLATFORM_ONLY_SEGMENTS = [
  "tenants",
  "subscriptions",
  "billing",
  "plans",
  "access-bundles",
  "role-templates",
  "global-holidays",
  "users",
  "audit-logs",
  "monitoring",
] as const;

export const SPA_FIRST_SEGMENTS: readonly string[] = [
  ...SPA_CORE_SEGMENTS,
  ...MARKETING_ANCHOR_IDS,
  ...TENANT_SEGMENTS,
  ...PLATFORM_ONLY_SEGMENTS,
];

/** Longest-first alternation: prefix-safe even before the boundary below. */
export const SPA_SEGMENT_ALTERNATION = [...SPA_FIRST_SEGMENTS]
  .sort((a, b) => b.length - a.length || a.localeCompare(b))
  .map((s) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"))
  .join("|");

/**
 * next.config.ts rewrite source for the SPA shell: first segment must be a
 * known segment, followed by end-of-path or a `/...` tail. `/employeesXYZ`
 * must NOT match. Root "/" needs no rewrite (filesystem page serves it).
 */
export const SPA_REWRITE_SOURCE = `/:path((?:${SPA_SEGMENT_ALTERNATION})(?:/.*)?)`;

/** Client-side gate helper (marketing fallthrough in marketing-app.tsx). */
export function isMarketingAnchor(segment: string): boolean {
  return (MARKETING_ANCHOR_IDS as readonly string[]).includes(segment);
}
