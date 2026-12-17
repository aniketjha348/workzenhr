// Client-safe public base domain (host only, no scheme/path/trailing slash).
// Mirrors NEXT_PUBLIC_BASE_DOMAIN with the production apex fallback so UI text
// never renders a placeholder `.example` domain when the env is absent in dev.

export const PUBLIC_BASE_DOMAIN_FALLBACK = "workzenhr.in";

export function normalizeBaseDomain(raw: string | undefined | null): string {
  const value = (raw ?? "")
    .trim()
    .replace(/^[a-z][a-z0-9+.-]*:\/\//i, "")
    .replace(/\/+$/, "")
    .toLowerCase();
  return value || PUBLIC_BASE_DOMAIN_FALLBACK;
}

export const BASE_DOMAIN = normalizeBaseDomain(process.env.NEXT_PUBLIC_BASE_DOMAIN);
