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
export const WWW_HOST = `www.${ROOT_DOMAIN}`
export const ADMIN_HOST = `admin.${ROOT_DOMAIN}`

/** Sandbox transport header; production uses the real Host header instead. */
export const HOST_HEADER = "x-workzenhr-host"

export type HostKind =
  | { kind: "www" }
  | { kind: "admin" }
  | { kind: "tenant"; slug: string }
  | { kind: "invalid" }

const HOST_RE = new RegExp(`^([a-z0-9][a-z0-9-]{0,29})\\.${ROOT_DOMAIN.replace(/\./g, "\\.")}$`)
const RESERVED = new Set(["www", "admin", "api", "mail", "ftp", "ns1", "ns2"])

/** Classify a hostname (with or without port) against the domain model. */
export function classifyHost(host: string | null | undefined): HostKind {
  if (!host) return { kind: "invalid" }
  const h = host.toLowerCase().trim().split(":")[0]
  if (h === ADMIN_HOST) return { kind: "admin" }
  if (h === WWW_HOST || h === ROOT_DOMAIN) return { kind: "www" }
  const m = HOST_RE.exec(h)
  if (!m) return { kind: "invalid" }
  const slug = m[1]
  if (RESERVED.has(slug)) return slug === "www" || slug === "admin" ? { kind: "www" } : { kind: "invalid" }
  return { kind: "tenant", slug }
}

/** Build a tenant hostname, e.g. acme.workzenhr.in */
export function tenantHost(slug: string): string {
  return `${slug}.${ROOT_DOMAIN}`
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
