// Post-signup tenant subdomain resolution — moved verbatim from
// `SignupPage.tsx`.

/**
 * Post-signup landing on the tenant's OWN subdomain login page.
 * Returns null when already on the right host or on a foreign
 * single-host sandbox (no configured base domain, non-localhost host),
 * where the auto-login cookie works in place.
 */
export function tenantSubdomainLoginUrl(slug: string): string | null {
  const { protocol, hostname, port } = window.location;
  const portPart = port ? `:${port}` : "";
  const base = process.env.NEXT_PUBLIC_BASE_DOMAIN?.trim()
    .replace(/^https?:\/\//i, "")
    .replace(/\/.*$/, "")
    .replace(/:\d+$/, "")
    .replace(/\.$/, "");
  if (base) {
    return hostname === `${slug}.${base}` ? null : `${protocol}//${slug}.${base}/login`;
  }
  if (hostname === "localhost" || hostname === "127.0.0.1" || hostname === "::1" || hostname.startsWith("[")) {
    return `${protocol}//${slug}.localhost${portPart}/login`;
  }
  if (hostname.endsWith(".localhost")) {
    return hostname === `${slug}.localhost` ? null : `${protocol}//${slug}.localhost${portPart}/login`;
  }
  return null;
}
