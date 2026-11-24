// ---------------------------------------------------------------------------
// Server environment configuration — every knob the app reads, in one place.
// Values come from .env (see .env.example for the full documented set).
// This module is server-side only (imported from src/lib/server/*).
// ---------------------------------------------------------------------------

function envInt(name: string, fallback: number): number {
  const raw = process.env[name]
  if (!raw) return fallback
  const n = parseInt(raw, 10)
  return Number.isFinite(n) && n > 0 ? n : fallback
}

function envBool(name: string, fallback: boolean): boolean {
  const raw = process.env[name]
  if (raw == null || raw === "") return fallback
  return raw === "true" || raw === "1"
}

/** Session lifetime for platform + tenant logins (days). */
export const AUTH_SESSION_TTL_DAYS = envInt("AUTH_SESSION_TTL_DAYS", 7)
export const AUTH_SESSION_TTL_SECONDS = AUTH_SESSION_TTL_DAYS * 86400

/**
 * Session cookie `Secure` flag. Defaults to true in production (HTTPS-only
 * cookies); the sandbox preview serves plain HTTP so it stays false there.
 */
export const AUTH_COOKIE_SECURE = envBool("AUTH_COOKIE_SECURE", process.env.NODE_ENV === "production")

/** Login brute-force protection: attempts per window. */
export const AUTH_LOGIN_RATE_LIMIT_MAX = envInt("AUTH_LOGIN_RATE_LIMIT_MAX", 10)
export const AUTH_LOGIN_RATE_LIMIT_WINDOW_MS = envInt("AUTH_LOGIN_RATE_LIMIT_WINDOW_MS", 5 * 60 * 1000)

/** "development" | "production" | "staging" — drives banners and diagnostics. */
export const APP_ENV = process.env.APP_ENV || process.env.NODE_ENV || "development"

/**
 * Shared cookie domain across all subdomains.
 * In development (*.localhost), returns "localhost" so Chrome/Edge/Firefox share the cookie
 * across localhost, acme.localhost, technova.localhost, admin.localhost.
 * In production (*.workzenhr.in), returns ".workzenhr.in".
 */
export function getCookieDomain(host?: string | null): string | undefined {
  if (!host) return undefined
  const cleanHost = host.toLowerCase().split(":")[0]
  // Browsers reject Domain=localhost on *.localhost hosts in many versions.
  // A host-only cookie (no Domain attribute) is accepted everywhere and the
  // virtual-host resolver reads the same cookie on each subdomain request.
  if (cleanHost.endsWith("localhost") || cleanHost === "localhost") {
    return undefined
  }
  const root = (process.env.NEXT_PUBLIC_APP_ROOT_DOMAIN || "workzenhr.in").split(":")[0]
  if (cleanHost.endsWith(root)) {
    return `.${root}`
  }
  return undefined
}
