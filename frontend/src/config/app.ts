// WorkZen HR — application identity + canonical public origin.
// Merged in W23 (plan §13.4) from src/lib/constants.ts (APP_NAME… block)
// and src/lib/site-url.ts (SITE_URL), both verbatim. NEXT_PUBLIC_BASE_DOMAIN
// is read with a literal process.env reference below so Next.js build-time
// inlining keeps working (§13.4 constraint 1).

export const APP_NAME = "WorkZen HR";
export const APP_TAGLINE = "HR, payroll and people ops in one platform";
export const APP_DESCRIPTION =
  "WorkZen HR is a multi-tenant HRMS platform that unifies employee records, attendance, leave, payroll, recruitment and performance — purpose-built for Indian companies.";

// Canonical public origin for metadata (metadataBase, OG, sitemap, robots,
// JSON-LD). Mirrors the build-time NEXT_PUBLIC_BASE_DOMAIN used by the
// client router; falls back to the platform-settings default domain
// (@/modules/platform-admin/services/platform-settings.server) so local/dev builds still emit absolute URLs.
// Server-only module: values are inlined into <head> metadata, never
// shipped as client JS logic.
const raw = process.env.NEXT_PUBLIC_BASE_DOMAIN?.trim().replace(/\/+$/, "");

export const SITE_URL = raw
  ? /^https?:\/\//i.test(raw)
    ? raw
    : `https://${raw}`
  : "https://workzenhr.example";
