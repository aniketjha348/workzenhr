// WorkZen HR — application identity + canonical public origin.
import { normalizeBaseDomain } from "./base-domain";
import { resolveSiteUrl } from "./site-url";

export const APP_NAME = "WorkZen HR";
export const APP_TAGLINE = "HR, payroll and people ops in one platform";
export const APP_DESCRIPTION =
  "WorkZen HR is a multi-tenant HRMS platform that unifies employee records, attendance, leave, payroll, recruitment and performance — purpose-built for Indian companies.";

// Keep this as a literal process.env reference: Next.js inlines
// NEXT_PUBLIC_* values at build time. The public site origin is the canonical
// source for SEO and metadata. NEXT_PUBLIC_BASE_DOMAIN remains a backward-
// compatible fallback for older deployments, but new deployments should set
// NEXT_PUBLIC_SITE_ORIGIN.
const configuredOrigin =
  process.env.NEXT_PUBLIC_SITE_ORIGIN?.trim() ||
  (process.env.NEXT_PUBLIC_BASE_DOMAIN?.trim()
    ? `https://${normalizeBaseDomain(process.env.NEXT_PUBLIC_BASE_DOMAIN)}`
    : undefined);

export const SITE_URL = resolveSiteUrl(configuredOrigin, process.env.NODE_ENV);
