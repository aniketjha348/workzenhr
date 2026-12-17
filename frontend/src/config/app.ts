// WorkZen HR — application identity + canonical public origin.
import { resolveSiteUrl } from "./site-url";

export const APP_NAME = "WorkZen HR";
export const APP_TAGLINE = "HR, payroll and people ops in one platform";
export const APP_DESCRIPTION =
  "WorkZen HR is a multi-tenant HRMS platform that unifies employee records, attendance, leave, payroll, recruitment and performance — purpose-built for Indian companies.";

// Keep this as a literal process.env reference: Next.js inlines
// NEXT_PUBLIC_* values at build time. Production builds must receive the real
// apex domain so metadata, JSON-LD, robots.txt and sitemap.xml cannot silently
// inherit the local-development placeholder.
export const SITE_URL = resolveSiteUrl(
  process.env.NEXT_PUBLIC_SITE_ORIGIN ?? process.env.NEXT_PUBLIC_BASE_DOMAIN,
  process.env.NODE_ENV,
);
