// ---------------------------------------------------------------------------
// Virtual-host layer — the subdomain model, made to work on a single origin.
//
// PRODUCTION MODEL (what this simulates):
//   www.workzenhr.in      → marketing site, workspace finder, signup
//   admin.workzenhr.in    → platform administration
//   {slug}.workzenhr.in   → tenant workspace (login + HRMS)
//
// The browser resolves the tenant from the real Host header and sends it with
// every request. The sandbox gateway exposes a single origin, so the subdomain
// is encoded as the FIRST SEGMENT OF THE HASH ROUTE (e.g. #/acme.workzenhr.in)
// and transported to APIs via the `X-WorkZenHR-Host` header — a stand-in for
// the Host header. Server code calls classifyHost() on whichever transport is
// available, so swapping to real DNS requires zero logic changes (see
// ARCHITECTURE.md → production mapping).
// ---------------------------------------------------------------------------

export const ROOT_DOMAIN = process.env.NEXT_PUBLIC_APP_ROOT_DOMAIN || "workzenhr.in"
const [rawRootHost, rawPort] = ROOT_DOMAIN.split(":")
export const ROOT_HOST = (rawRootHost || "workzenhr.in").toLowerCase()
export const PORT_SUFFIX = rawPort ? `:${rawPort}` : ""

export const WWW_HOST = ROOT_HOST === "localhost" ? `localhost${PORT_SUFFIX}` : `www.${ROOT_HOST}${PORT_SUFFIX}`
export const ADMIN_HOST = `admin.${ROOT_HOST}${PORT_SUFFIX}`

/** Sandbox transport header; production uses the real Host header instead. */
export const HOST_HEADER = "x-workzenhr-host"

export type HostKind =
  | { kind: "www" }
  | { kind: "admin" }
  | { kind: "tenant"; slug: string }
  | { kind: "invalid" }

const RESERVED = new Set(["www", "admin", "api", "mail", "ftp", "ns1", "ns2"])

/** Classify a hostname (with or without port) against the domain model. */
export function classifyHost(host: string | null | undefined): HostKind {
  if (!host) return { kind: "invalid" }
  const cleanHost = host.toLowerCase().trim()
  const h = cleanHost.split(":")[0]

  // 1. Localhost and loopback subdomains (Developer mode & single-source-of-truth local testing)
  if (h === "localhost" || h === "127.0.0.1" || h === "www.localhost") return { kind: "www" }
  if (h === "admin.localhost") return { kind: "admin" }
  if (h.endsWith(".localhost")) {
    const slug = h.slice(0, -".localhost".length)
    if (slug && !slug.includes(".")) {
      if (RESERVED.has(slug)) return slug === "www" || slug === "admin" ? { kind: "www" } : { kind: "invalid" }
      return { kind: "tenant", slug }
    }
  }

  // 2. Production or configured ROOT_HOST model
  if (h === `admin.${ROOT_HOST}` || cleanHost === ADMIN_HOST.toLowerCase()) return { kind: "admin" }
  if (h === `www.${ROOT_HOST}` || h === ROOT_HOST || cleanHost === WWW_HOST.toLowerCase()) return { kind: "www" }

  if (h.endsWith(`.${ROOT_HOST}`)) {
    const slug = h.slice(0, -(`.${ROOT_HOST}`).length)
    if (slug && !slug.includes(".")) {
      if (RESERVED.has(slug)) return slug === "www" || slug === "admin" ? { kind: "www" } : { kind: "invalid" }
      return { kind: "tenant", slug }
    }
  }

  return { kind: "invalid" }
}

/** Build a tenant hostname, e.g. acme.localhost:3000 or acme.workzenhr.in */
export function tenantHost(slug: string): string {
  return `${slug}.${ROOT_HOST}${PORT_SUFFIX}`
}

// ---------------- hash-route parsing ----------------

export interface HashRoute {
  /** Virtual host encoded in the hash (www.workzenhr.in when absent/legacy). */
  host: string
  /** True when the hash actually encoded a host segment (vs legacy path-only). */
  hostExplicit: boolean
  path: string
  query: URLSearchParams
}

/**
 * Parse the location hash into a virtual host + path.
 *   #/acme.workzenhr.in/login  → { host: "acme.workzenhr.in", path: "/login" }
 *   #/acme.workzenhr.in        → { host: "acme.workzenhr.in", path: "/" }
 *   #/login  #/signup  #/admin  #/app  #/   → legacy paths on the www host
 */
export function parseHash(hash: string): HashRoute {
  const raw = (hash || "").replace(/^#/, "") || "/"
  const [beforeQuery, queryStr = ""] = raw.split("?")
  const segments = beforeQuery.split("/").filter(Boolean)
  if (segments.length > 0 && segments[0].includes(".")) {
    const host = segments[0].toLowerCase()
    const rest = segments.slice(1)
    return {
      host,
      hostExplicit: true,
      path: "/" + rest.join("/"),
      query: new URLSearchParams(queryStr),
    }
  }
  return {
    host: WWW_HOST,
    hostExplicit: false,
    path: "/" + segments.join("/"),
    query: new URLSearchParams(queryStr),
  }
}

/** Build a hash-route target for a host, e.g. hostUrl("acme.workzenhr.in", "/login"). */
export function hostUrl(host: string, path = "/"): string {
  return `${host}${path === "/" ? "" : path}`
}

/**
 * Read the sub-path that follows the host segment inside a hash route.
 *   hostSubPath("#acme.workzenhr.in/employees/42", "acme.workzenhr.in", "dashboard")
 *     → "employees/42"
 * Legacy deep paths (#/app/xyz, #/admin/xyz) are also understood so in-app
 * navigation keeps working across the migration.
 */
export function hostSubPath(hash: string, host: string, fallback = ""): string {
  const raw = (hash || "").replace(/^#/, "")
  if (raw.startsWith(host)) {
    return raw.slice(host.length).replace(/^\//, "") || fallback
  }
  const legacy = host === ADMIN_HOST ? "admin" : "app"
  const m = raw.match(new RegExp(`^/?${legacy}/?(.*)$`))
  return (m ? m[1] : "") || fallback
}
