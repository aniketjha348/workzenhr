// ---------------------------------------------------------------------------
// Authentication — session tokens in DB + httpOnly cookie.
// Platform admins and tenant users are SEPARATE identities (separate tables,
// separate session kinds) and are never interchangeable.
// ---------------------------------------------------------------------------
import { createHash, randomBytes } from "crypto"
import { platformDb } from "@/lib/db"
import { verifyPassword } from "./passwords"
import { ApiError } from "./errors"
import { classifyHost, HOST_HEADER, type HostKind } from "@/lib/host"
import { AUTH_SESSION_TTL_DAYS, AUTH_LOGIN_RATE_LIMIT_MAX, AUTH_LOGIN_RATE_LIMIT_WINDOW_MS } from "./env"

export const SESSION_COOKIE = "mhr_session"
const SESSION_TTL_DAYS = AUTH_SESSION_TTL_DAYS

function hashSessionToken(token: string): string {
  return createHash("sha256").update(token).digest("hex")
}

export interface PlatformCtx {
  kind: "PLATFORM"
  user: { id: string; email: string; name: string; role: string; status: string }
}

export interface TenantCtx {
  kind: "TENANT"
  user: {
    id: string; email: string; name: string; role: string; status: string
    employeeId: string | null
  }
  tenant: { id: string; slug: string; name: string; status: string; timezone?: string; branding: Record<string, unknown> }
}

export type AuthCtx = PlatformCtx | TenantCtx

export async function createSession(kind: "PLATFORM" | "TENANT", userId: string, ip?: string, userAgent?: string) {
  const token = randomBytes(32).toString("hex")
  const tokenHash = hashSessionToken(token)
  const expiresAt = new Date(Date.now() + SESSION_TTL_DAYS * 86400000)
  await platformDb.authSession.create({
    data: { token: tokenHash, kind, platformUserId: kind === "PLATFORM" ? userId : null, tenantUserId: kind === "TENANT" ? userId : null, expiresAt, ip, userAgent },
  })
  return { token, expiresAt }
}

export async function destroySession(token: string) {
  await platformDb.authSession.deleteMany({ where: { token: hashSessionToken(token) } })
}

export function extractSessionToken(req: Request): string | null {
  const cookieHeader = req.headers.get("cookie") || ""
  const match = cookieHeader.match(new RegExp(`(?:^|;\\s*)${SESSION_COOKIE}=([^;]+)`))
  if (match?.[1]) return match[1]
  const authHeader = req.headers.get("authorization") || ""
  const bearer = authHeader.match(/^Bearer\s+(.+)$/i)
  return bearer?.[1]?.trim() || null
}

/** Both credential sources, so a conflict can be rejected instead of silently picked. */
export function extractCredentials(req: Request): { cookieToken: string | null; bearerToken: string | null } {
  const cookieHeader = req.headers.get("cookie") || ""
  const match = cookieHeader.match(new RegExp(`(?:^|;\\s*)${SESSION_COOKIE}=([^;]+)`))
  const authHeader = req.headers.get("authorization") || ""
  const bearer = authHeader.match(/^Bearer\s+(.+)$/i)
  return {
    cookieToken: match?.[1] || null,
    bearerToken: bearer?.[1]?.trim() || null,
  }
}

/**
 * Thrown when the auth store itself is unavailable (DB outage, bad connection).
 * Callers must surface this as 503 — NOT as "unauthenticated" — so an incident is
 * not mistaken for expired sessions.
 */
export class AuthBackendError extends Error {
  constructor(cause: unknown) {
    super(`Auth backend unavailable: ${cause instanceof Error ? cause.message : String(cause)}`)
    this.name = "AuthBackendError"
  }
}

export async function getAuth(req: Request): Promise<AuthCtx | null> {
  const { cookieToken, bearerToken } = extractCredentials(req)

  // Two credentials that disagree mean one of them belongs to a different
  // identity/tenant (e.g. a WebView sharing cookies while the app sends its own
  // bearer). Pick neither: silently preferring the cookie authenticates the
  // wrong user.
  if (cookieToken && bearerToken && cookieToken !== bearerToken) {
    throw new ApiError(401, "Conflicting session credentials. Sign in again.", "CREDENTIAL_CONFLICT")
  }
  // A bearer token must not be usable from a browser context (an XSS could mint
  // one and then bypass SameSite/Origin protection with it).
  if (bearerToken && req.headers.get("origin")) {
    throw new ApiError(401, "Bearer credentials are not accepted from a browser context. Sign in again.", "BEARER_NOT_ALLOWED")
  }

  const token = cookieToken || bearerToken
  if (!token) return null
  try {
    return await resolveSession(token)
  } catch (error) {
    if (error instanceof AuthBackendError) throw error
    throw new AuthBackendError(error)
  }
}

async function resolveSession(token: string): Promise<AuthCtx | null> {
  const session = await platformDb.authSession.findUnique({ where: { token: hashSessionToken(token) } })
  if (!session || session.expiresAt < new Date()) {
    if (session) await destroySession(token)
    return null
  }
  if (session.kind === "PLATFORM" && session.platformUserId) {
    const u = await platformDb.platformUser.findUnique({ where: { id: session.platformUserId } })
    if (!u || u.status !== "ACTIVE") return null
    return { kind: "PLATFORM", user: { id: u.id, email: u.email, name: u.name, role: u.role, status: u.status } }
  }
  if (session.kind === "TENANT" && session.tenantUserId) {
    const u = await platformDb.tenantUser.findUnique({ where: { id: session.tenantUserId }, include: { tenant: true } })
    if (!u || u.status !== "ACTIVE" || !u.tenant) return null
    // suspended / deleted tenants lock out their users entirely
    if (u.tenant.status === "SUSPENDED" || u.tenant.status === "DELETED") return null
    return {
      kind: "TENANT",
      user: { id: u.id, email: u.email, name: u.name, role: u.role, status: u.status, employeeId: u.employeeId },
      tenant: { id: u.tenant.id, slug: u.tenant.slug, name: u.tenant.name, status: u.tenant.status, branding: safeJson(u.tenant.branding) },
    }
  }
  return null
}

export function safeJson(s: string | null | undefined): Record<string, unknown> {
  try { return s ? JSON.parse(s) : {} } catch { return {} }
}

/**
 * Resolve the virtual host for a request.
 * Sandbox: the client transports the hash-encoded subdomain in `X-WorkZenHR-Host`.
 * Production: the real `Host` header carries the subdomain (this fallback already
 * works — classifyHost parses hostnames identically).
 */
export function resolveVirtualHost(req: Request): HostKind {
  const allowVirtualHeader = process.env.NODE_ENV !== "production" || process.env.ALLOW_VIRTUAL_HOST_HEADER === "true"
  const transport = (allowVirtualHeader ? req.headers.get(HOST_HEADER) : null) || req.headers.get("host")
  return classifyHost(transport)
}

// ---- login ----
export interface LoginResult {
  ok: boolean
  reason?: "INVALID" | "SUSPENDED" | "INVITED" | "TENANT_MISMATCH" | "LOCKED" | "PASSWORD_RESET_REQUIRED"
  ctx?: AuthCtx
}

export async function loginPlatformUser(email: string, password: string, ip?: string): Promise<LoginResult> {
  const u = await platformDb.platformUser.findUnique({ where: { email } })
  if (!u || !verifyPassword(password, u.passwordHash)) return { ok: false, reason: "INVALID" }
  if (u.status !== "ACTIVE") return { ok: false, reason: "SUSPENDED" }
  const s = await createSession("PLATFORM", u.id, ip)
  await platformDb.platformUser.update({ where: { id: u.id }, data: { lastLoginAt: new Date() } })
  return { ok: true, ctx: { kind: "PLATFORM", user: { id: u.id, email: u.email, name: u.name, role: u.role, status: u.status } }, ...s } as LoginResult & { token?: string }
}

export async function loginTenantUser(email: string, password: string, workspaceSlug?: string, ip?: string): Promise<LoginResult> {
  // When a workspace slug is known (from the virtual host in production, or the
  // hash-encoded host in the sandbox) the account MUST belong to that tenant.
  // Tenant context is ALWAYS resolved server-side from the user record — never
  // from client-supplied identifiers.
  let u: (import("@prisma/client").TenantUser & { tenant: import("@prisma/client").Tenant }) | null = null

  if (workspaceSlug) {
    const tenant = await platformDb.tenant.findUnique({ where: { slug: workspaceSlug } })
    if (!tenant) return { ok: false, reason: "INVALID" }
    const candidates = await platformDb.tenantUser.findMany({ where: { email, tenantId: tenant.id }, include: { tenant: true } })
    u = candidates[0] || null
  } else {
    // No workspace context: refuse rather than scanning every tenant (cross-tenant
    // ambiguity + O(N) scan). Callers must supply a host-derived or explicit slug.
    return { ok: false, reason: "INVALID" }
  }

  if (!u || !verifyPassword(password, u.passwordHash)) return { ok: false, reason: "INVALID" }
  if (u.status === "INVITED") return { ok: false, reason: "INVITED" }
  if (u.status !== "ACTIVE") return { ok: false, reason: "SUSPENDED" }
  if (u.mustChangePassword) return { ok: false, reason: "PASSWORD_RESET_REQUIRED" }
  if (workspaceSlug && u.tenant.slug !== workspaceSlug) return { ok: false, reason: "TENANT_MISMATCH" }
  if (u.tenant.status === "SUSPENDED" || u.tenant.status === "DELETED") return { ok: false, reason: "SUSPENDED" }
  const s = await createSession("TENANT", u.id, ip)
  await platformDb.tenantUser.update({ where: { id: u.id }, data: { lastLoginAt: new Date() } })
  return {
    ok: true,
    ctx: { kind: "TENANT", user: { id: u.id, email: u.email, name: u.name, role: u.role, status: u.status, employeeId: u.employeeId }, tenant: { id: u.tenant.id, slug: u.tenant.slug, name: u.tenant.name, status: u.tenant.status, branding: safeJson(u.tenant.branding) } },
    ...s,
  } as LoginResult & { token?: string }
}
