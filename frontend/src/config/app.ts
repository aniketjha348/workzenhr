// WorkZen HR — application identity + canonical public origin.
// Merged in W23 (plan §13.4) from src/lib/constants.ts (APP_NAME… block)
// and src/lib/site-url.ts (SITE_URL), both verbatim. NEXT_PUBLIC_BASE_DOMAIN
// is read with a literal process.env reference below so Next.js build-time
// inlining keeps working (§13.4 constraint 1).

export const APP_NAME = "WorkZen HR";
export const APP_TAGLINE = "HR, payroll and people ops in one platform";
export const APP_DESCRIPTION =
  "WorkZen HR is a multi-tenant HRMS platform that unifies employee records, attendance, leave, payroll, recruitment and performance — purpose-built for Indian companies.";

// Dev-only fallback when no domain is configured; production builds must
// supply a valid public NEXT_PUBLIC_BASE_DOMAIN (see resolveSiteOrigin).
const LOCAL_DEV_ORIGIN = "http://localhost:3000";
const PROD_ENV_NAME = "NEXT_PUBLIC_BASE_DOMAIN";

export interface SiteOriginOptions {
  production?: boolean;
}

function invalidOrigin(reason: string): Error {
  return new Error(
    `${PROD_ENV_NAME} is invalid: ${reason} Set it to the public apex domain, e.g. workzenhr.in (https://workzenhr.in).`,
  );
}

function isLoopbackHostname(hostname: string): boolean {
  const host = hostname.toLowerCase();
  return host === "localhost" || host === "127.0.0.1" || host === "[::1]" || host === "::1";
}

function isValidHostname(hostname: string): boolean {
  if (!hostname || hostname.length > 253) return false;
  if (hostname.includes(":") || hostname.startsWith(".") || hostname.endsWith(".")) {
    return false;
  }
  if (hostname.includes("..")) return false;
  const labels = hostname.split(".");
  if (labels.length < 2) return false;
  const labelPattern = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i;
  const tldPattern = /^(?:[a-z]{2,63}|xn--[a-z0-9-]{1,59})$/i;
  return labels.every((label) => labelPattern.test(label)) && tldPattern.test(labels[labels.length - 1]);
}

/**
 * Normalizes NEXT_PUBLIC_BASE_DOMAIN into the canonical public origin:
 * `https://<host>` (no trailing slash, no path/query/hash, no credentials).
 * Production builds throw a clear error when the value is missing or not a
 * valid public HTTPS origin; non-production falls back to localhost for dev.
 */
export function resolveSiteOrigin(
  rawDomain: string | undefined | null,
  { production = process.env.NODE_ENV === "production" }: SiteOriginOptions = {},
): string {
  const raw = (rawDomain ?? "").trim();
  if (!raw) {
    if (production) {
      throw new Error(
        `${PROD_ENV_NAME} is required for production builds. Set it to the public apex domain, e.g. workzenhr.in (https://workzenhr.in).`,
      );
    }
    return LOCAL_DEV_ORIGIN;
  }

  const trimmed = raw.replace(/\/+$/, "");
  const hasScheme = /^[a-z][a-z0-9+.-]*:\/\//i.test(trimmed);
  const bareLoopback = /^(localhost|127\.0\.0\.1|\[::1\])(:\d+)?$/i.test(trimmed);
  if (production && bareLoopback) {
    throw invalidOrigin(`"${trimmed}" is not a public production domain.`);
  }
  const candidate = hasScheme
    ? trimmed
    : `${bareLoopback ? "http" : "https"}://${trimmed}`;

  let url: URL;
  try {
    url = new URL(candidate);
  } catch {
    throw invalidOrigin(`"${raw}" is not a valid origin.`);
  }
  if (url.username || url.password) {
    throw invalidOrigin("credentials are not allowed.");
  }
  if (url.pathname && url.pathname !== "/") {
    throw invalidOrigin("paths are not allowed in the base domain.");
  }
  if (url.search) {
    throw invalidOrigin("query strings are not allowed.");
  }
  if (url.hash) {
    throw invalidOrigin("fragments are not allowed.");
  }
  if (production) {
    if (url.protocol !== "https:") {
      throw invalidOrigin("production origins must use https.");
    }
    if (url.port) {
      throw invalidOrigin("custom ports are not allowed in production.");
    }
    if (isLoopbackHostname(url.hostname) || /\.example$/i.test(url.hostname)) {
      throw invalidOrigin(`"${url.hostname}" is not a public production domain.`);
    }
    if (!isValidHostname(url.hostname)) {
      throw invalidOrigin(`"${url.hostname}" is not a valid domain name.`);
    }
  } else if (!isLoopbackHostname(url.hostname) && !isValidHostname(url.hostname)) {
    throw invalidOrigin(`"${url.hostname}" is not a valid domain name.`);
  }

  return `${url.protocol}//${url.host}`;
}

// Canonical public origin for metadata (metadataBase, OG, sitemap, robots,
// JSON-LD). Mirrors the build-time NEXT_PUBLIC_BASE_DOMAIN used by the
// client router; production builds fail fast when it is missing or invalid.
// Server-only module: values are inlined into <head> metadata, never
// shipped as client JS logic.
export const SITE_URL = resolveSiteOrigin(process.env.NEXT_PUBLIC_BASE_DOMAIN);
