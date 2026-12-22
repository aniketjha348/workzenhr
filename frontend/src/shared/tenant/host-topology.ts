// WorkZen HR — hostname topology classification (pure, client-safe).
//
// In production the same app is served from several hosts:
//   example.com            marketing site
//   platform.example.com   platform administration console (only label)
//   {tenant}.example.com   tenant HRMS workspace
// In dev (single host) everything runs from localhost with hash routes.
//
// This module is shared by server routes (hostname auth gates) and the client
// router (host-aware default landing). The base domain is explicit rather than
// guessed from label counts: server-side it comes from platform settings,
// client-side from NEXT_PUBLIC_BASE_DOMAIN (they must match in production).
// Unmatched public-looking hosts fail closed to "marketing".
export type HostSurface = "local" | "marketing" | "platform" | "tenant";

export interface HostTopology {
  surface: HostSurface;
  hostname: string;
  /** First label on tenant/platform/marketing hosts (tenant slug, 'platform', 'www'). */
  slug: string | null;
  /** Apex base domain ('example.com', 'localhost'). */
  base: string;
}

// Same shape as the tenant slug rule (constants.ts SLUG_REGEX): 3-30 chars,
// lowercase letters/numbers/hyphens, no edge hyphens. (Was 3-40 — a 31-40
// char subdomain classified as a tenant that signup could never create.)
const SLUG_RE = /^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$/;
const IPV4_RE = /^\d{1,3}(?:\.\d{1,3}){3}$/;
// Only "platform" is a console label — deliberately no "admin" alias:
// the canonical (and only) platform console host is platform.<base>.
const PLATFORM_LABELS = new Set(["platform"]);

/**
 * Resolve the apex marketing website URL from env vars or the current host.
 * Prevents `platform.<base>` links from looping back into `/admin/login`.
 */
export function resolveMarketingUrl(configuredUrl?: string | null, baseDomain?: string | null): string {
  const trimmed = configuredUrl?.trim();
  if (trimmed) return trimmed;
  const normBase = normalizeDomain(baseDomain);
  if (normBase && normBase !== "localhost" && normBase !== "127.0.0.1") {
    return `https://${normBase}`;
  }
  if (typeof window !== "undefined") {
    const topology = parseHostTopology(window.location.hostname, baseDomain);
    if (topology.surface === "platform" || topology.surface === "tenant") {
      const port = window.location.port ? `:${window.location.port}` : "";
      const proto = topology.base === "localhost" ? window.location.protocol : "https:";
      return `${proto}//${topology.base}${port}`;
    }
  }
  return "/";
}

/** Normalize a configured domain: strip scheme, path, port and edge dots. */
export function normalizeDomain(value: string | null | undefined): string {
  if (!value) return "";
  return value
    .trim()
    .toLowerCase()
    .replace(/^[a-z][a-z0-9+.-]*:\/\//, "")
    .split("/")[0]
    .replace(/:\d+$/, "")
    .replace(/\.$/, "")
    .replace(/^\.+/, "");
}

export function parseHostTopology(host: string | null | undefined, baseDomain?: string | null): HostTopology {
  const raw = (host ?? "").trim().toLowerCase();
  // Tolerate a port; IPv6 literals are local infrastructure, never a tenant.
  const hostname = (raw.startsWith("[") ? raw : raw.split(":")[0]).replace(/\.$/, "");
  const base = normalizeDomain(baseDomain);

  if (
    !hostname ||
    hostname === "localhost" ||
    hostname === "127.0.0.1" ||
    hostname === "::1" ||
    hostname.startsWith("[") ||
    IPV4_RE.test(hostname)
  ) {
    return { surface: "local", hostname, slug: null, base: hostname || "localhost" };
  }

  const labels = hostname.split(".").filter(Boolean);
  const sub = labels[0] ?? "";

  // Dev subdomain topology: acme.localhost / platform.localhost.
  if (hostname.endsWith(".localhost")) {
    if (PLATFORM_LABELS.has(sub)) return { surface: "platform", hostname, slug: null, base: "localhost" };
    if (sub === "www") return { surface: "marketing", hostname, slug: null, base: "localhost" };
    // Same validation as the configured-base branch below: exactly one
    // label, and it must be a creatable slug shape (3-30 chars). Anything
    // else (nested foo.bar.localhost, 31-char or edge-hyphen labels) fails
    // closed to marketing instead of masquerading as a tenant surface.
    if (labels.length === 2 && SLUG_RE.test(sub)) {
      return { surface: "tenant", hostname, slug: sub, base: "localhost" };
    }
    return { surface: "marketing", hostname, slug: null, base: "localhost" };
  }

  if (base) {
    if (hostname === base || hostname === `www.${base}`) {
      return { surface: "marketing", hostname, slug: null, base };
    }
    if (hostname === `platform.${base}`) {
      return { surface: "platform", hostname, slug: null, base };
    }
    if (hostname.endsWith(`.${base}`)) {
      const tenant = hostname.slice(0, -(base.length + 1));
      if (!tenant.includes(".") && SLUG_RE.test(tenant)) {
        return { surface: "tenant", hostname, slug: tenant, base };
      }
    }
    // Unknown host under/around the configured base: fail closed.
    return { surface: "marketing", hostname, slug: null, base };
  }

  // No configured base: only reserved labels are unambiguous; everything
  // else stays on the single-host (hash-routed) app.
  if (PLATFORM_LABELS.has(sub)) {
    return { surface: "platform", hostname, slug: null, base: labels.slice(1).join(".") };
  }
  if (sub === "www") {
    return { surface: "marketing", hostname, slug: null, base: labels.slice(1).join(".") };
  }
  return { surface: "local", hostname, slug: null, base: hostname };
}

/** True when the host is the configured apex itself (or its www alias) —
 *  the one marketing surface that must never serve app APIs. Foreign
 *  hosts (single-host sandbox/preview deployments) are not the apex. */
function isConfiguredApex(topology: HostTopology): boolean {
  const base = topology.base;
  return !!base && (topology.hostname === base || topology.hostname === `www.${base}`);
}

/**
 * Per-request host binding for tenant sessions: a tenant session is only
 * valid on its own workspace subdomain (slug match), its verified custom
 * domain, bare localhost (dev), or a foreign single-host sandbox.
 * The marketing apex, the platform host, and other tenants' subdomains
 * are rejected. Login is already host-bound; this closes the documented
 * but previously unimplemented per-request cross-check.
 */
export function tenantSurfaceAllowed(
  topology: HostTopology,
  tenantSlug: string,
  customDomain?: string | null,
  domainVerified?: boolean,
): boolean {
  if (domainVerified && customDomain && topology.hostname === normalizeDomain(customDomain)) {
    return true;
  }
  switch (topology.surface) {
    case "tenant":
      return topology.slug === tenantSlug;
    case "platform":
      return false;
    case "local":
      return true;
    case "marketing":
      return !isConfiguredApex(topology);
  }
}

/**
 * Per-request host binding for platform sessions: valid only on the
 * operator subdomain (platform label). Outside production, bare localhost
 * and single-host sandboxes are also allowed for development. The marketing
 * apex and tenant-controlled custom domains are NEVER accepted in
 * production: a platform cookie stored there could be exfiltrated when the
 * tenant repoints its DNS (SEC-05).
 */
export function platformSurfaceAllowed(topology: HostTopology): boolean {
  if (topology.surface === "platform") return true;
  if (topology.surface === "tenant") return false;
  if (process.env.NODE_ENV === "production") return false;
  return topology.surface === "local" || (topology.surface === "marketing" && !isConfiguredApex(topology));
}

/** Self-serve signup runs on the marketing site (or local dev) only —
 *  never on a tenant workspace or the platform console host. */
export function signupSurfaceAllowed(topology: HostTopology): boolean {
  return topology.surface === "marketing" || topology.surface === "local";
}
