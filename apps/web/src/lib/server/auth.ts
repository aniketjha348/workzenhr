// ---------------------------------------------------------------------------
// Authentication — session tokens in DB + httpOnly cookie.
// Platform admins and tenant users are SEPARATE identities (separate tables,
// separate session kinds) and are never interchangeable.
// ---------------------------------------------------------------------------
import { randomBytes } from "crypto"
import { db } from "@/lib/db"
import { verifyPassword } from "./passwords"
import { classifyHost, HOST_HEADER, type HostKind } from "@/lib/host"
import { AUTH_SESSION_TTL_DAYS, AUTH_LOGIN_RATE_LIMIT_MAX, AUTH_LOGIN_RATE_LIMIT_WINDOW_MS } from "./env"

export const SESSION_COOKIE = "mhr_session"
const SESSION_TTL_DAYS = AUTH_SESSION_TTL_DAYS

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
  tenant: { id: string; slug: string; name: string; status: string; branding: Record<string, unknown> }
}

export type AuthCtx = PlatformCtx | TenantCtx

export async function createSession(kind: "PLATFORM" | "TENANT", userId: string, ip?: string, userAgent?: string) {
  const token = randomBytes(32).toString("hex")
  const expiresAt = new Date(Date.now() + SESSION_TTL_DAYS * 86400000)
  await db.authSession.create({
    data: { token, kind, platformUserId: kind === "PLATFORM" ? userId : null, tenantUserId: kind === "TENANT" ? userId : null, expiresAt, ip, userAgent },
  })
  return { token, expiresAt }
}

export async function destroySession(token: string) {
  await db.authSession.deleteMany({ where: { token } })
}

export async function getAuth(req: Request): Promise<AuthCtx | null> {
  const cookieHeader = req.headers.get("cookie") || ""
  const match = cookieHeader.match(new RegExp(`(?:^|;\\s*)${SESSION_COOKIE}=([^;]+)`))
  if (!match) return null
  const token = match[1]
  const session = await db.authSession.findUnique({ where: { token } })
  if (!session || session.expiresAt < new Date()) {
    if (session) await destroySession(token)
    return null
  }
  if (session.kind === "PLATFORM" && session.platformUserId) {
    const u = await db.platformUser.findUnique({ where: { id: session.platformUserId } })
    if (!u || u.status !== "ACTIVE") return null
    return { kind: "PLATFORM", user: { id: u.id, email: u.email, name: u.name, role: u.role, status: u.status } }
  }
  if (session.kind === "TENANT" && session.tenantUserId) {
    const u = await db.tenantUser.findUnique({ where: { id: session.tenantUserId }, include: { tenant: true } })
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
  const transport = req.headers.get(HOST_HEADER) || req.headers.get("host")
  return classifyHost(transport)
}

// ---- login ----
export interface LoginResult {
  ok: boolean
  reason?: "INVALID" | "SUSPENDED" | "TENANT_MISMATCH" | "LOCKED"
  ctx?: AuthCtx
}

export async function loginPlatformUser(email: string, password: string, ip?: string): Promise<LoginResult> {
  const u = await db.platformUser.findUnique({ where: { email } })
  if (!u || !verifyPassword(password, u.passwordHash)) return { ok: false, reason: "INVALID" }
  if (u.status !== "ACTIVE") return { ok: false, reason: "SUSPENDED" }
  const s = await createSession("PLATFORM", u.id, ip)
  await db.platformUser.update({ where: { id: u.id }, data: { lastLoginAt: new Date() } })
  return { ok: true, ctx: { kind: "PLATFORM", user: { id: u.id, email: u.email, name: u.name, role: u.role, status: u.status } }, ...s } as LoginResult & { token?: string }
}

export async function loginTenantUser(email: string, password: string, workspaceSlug?: string, ip?: string): Promise<LoginResult> {
  // When a workspace slug is known (from the virtual host in production, or the
  // hash-encoded host in the sandbox) the account MUST belong to that tenant.
  // Tenant context is ALWAYS resolved server-side from the user record — never
  // from client-supplied identifiers.
  let u: (import("@prisma/client").TenantUser & { tenant: import("@prisma/client").Tenant }) | null = null

  if (workspaceSlug) {
    const tenant = await db.tenant.findUnique({ where: { slug: workspaceSlug } })
    if (!tenant) return { ok: false, reason: "INVALID" }
    const candidates = await db.tenantUser.findMany({ where: { email, tenantId: tenant.id }, include: { tenant: true } })
    u = candidates[0] || null
  } else {
    // When no workspaceSlug is specified (e.g. legacy direct test), check active tenants
    const tenants = await db.tenant.findMany({ where: { status: "ACTIVE" } })
    for (const t of tenants) {
      const candidates = await db.tenantUser.findMany({ where: { email, tenantId: t.id }, include: { tenant: true } })
      if (candidates.length > 0) {
        u = candidates[0]
        break
      }
    }
  }

  if (!u || !verifyPassword(password, u.passwordHash)) return { ok: false, reason: "INVALID" }
  if (u.status !== "ACTIVE") return { ok: false, reason: "SUSPENDED" }
  if (workspaceSlug && u.tenant.slug !== workspaceSlug) return { ok: false, reason: "TENANT_MISMATCH" }
  if (u.tenant.status === "SUSPENDED" || u.tenant.status === "DELETED") return { ok: false, reason: "SUSPENDED" }
  const s = await createSession("TENANT", u.id, ip)
  await db.tenantUser.update({ where: { id: u.id }, data: { lastLoginAt: new Date(), tempPassword: null } })
  return {
    ok: true,
    ctx: { kind: "TENANT", user: { id: u.id, email: u.email, name: u.name, role: u.role, status: u.status, employeeId: u.employeeId }, tenant: { id: u.tenant.id, slug: u.tenant.slug, name: u.tenant.name, status: u.tenant.status, branding: safeJson(u.tenant.branding) } },
    ...s,
  } as LoginResult & { token?: string }
}

// ---- brute-force protection (in-memory; Redis in production) ----
const attempts = new Map<string, { count: number; resetAt: number }>()
export function checkRateLimit(key: string, max: number, windowMs: number): boolean {
  const now = Date.now()
  const rec = attempts.get(key)
  if (!rec || rec.resetAt < now) {
    attempts.set(key, { count: 1, resetAt: now + windowMs })
    return true
  }
  if (rec.count >= max) return false
  rec.count += 1
  return true
}
export function clearRateLimit(key: string) {
  attempts.delete(key)
}
