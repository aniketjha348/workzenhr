// Client-safe public base domain (host only, no scheme/path/trailing slash).
//
// Enterprise rule: the public site origin is the canonical source. When
// NEXT_PUBLIC_BASE_DOMAIN is not explicitly provided, derive the base domain
// from NEXT_PUBLIC_SITE_ORIGIN. This keeps one source of truth while still
// allowing an explicit override for special environments (for example, E2E
// builds that intentionally use an empty base domain).
//
// In production, both values may not be missing: fail fast instead of
// silently using a placeholder domain.

export const PUBLIC_BASE_DOMAIN_FALLBACK = "workzenhr.in";

export function normalizeBaseDomain(raw: string | undefined | null): string {
  const value = (raw ?? "")
    .trim()
    .replace(/^[a-z][a-z0-9+.-]*:\/\//i, "")
    .replace(/\/+$/, "")
    .toLowerCase();
  return value || PUBLIC_BASE_DOMAIN_FALLBACK;
}

function resolveBaseDomain(): string {
  // An explicitly provided value wins, including an explicit empty string.
  // This preserves environments that intentionally disable host topology.
  if (process.env.NEXT_PUBLIC_BASE_DOMAIN !== undefined) {
    const raw = process.env.NEXT_PUBLIC_BASE_DOMAIN.trim();
    return raw ? normalizeBaseDomain(raw) : "";
  }

  const origin = process.env.NEXT_PUBLIC_SITE_ORIGIN?.trim();
  if (origin) {
    return normalizeBaseDomain(origin);
  }

  if (process.env.NODE_ENV !== "production") {
    return PUBLIC_BASE_DOMAIN_FALLBACK;
  }

  throw new Error(
    "Invalid NEXT_PUBLIC_BASE_DOMAIN: the value is required in production. " +
      "Set NEXT_PUBLIC_SITE_ORIGIN or NEXT_PUBLIC_BASE_DOMAIN before building.",
  );
}

export const BASE_DOMAIN = resolveBaseDomain();