// ---------------------------------------------------------------------------
// API plumbing: typed responses, guards, validation, audit, rate limiting.
// ---------------------------------------------------------------------------
import { PAYROLL_STAFF_ROLES } from "@/lib/roles"
import { NextResponse } from "next/server"
import { z } from "zod"
import { db, platformDb } from "@/lib/db"
import { getAuth, resolveVirtualHost, AuthBackendError, type PlatformCtx, type TenantCtx } from "./auth"
import { can, type Permission } from "@/lib/rbac"
import { runWithTenantContext } from "./tenant-context"
import { ApiError } from "./errors"
import { moduleForPermission, effectiveModulesForPlan, cheapestPlanWithModule, MODULES } from "@/lib/plans"
import { reconcileSubscription, PAST_DUE_GRACE_DAYS } from "./subscription-lifecycle"
import { getGlobalSettings, disabledModuleKeys } from "./global-settings"

/**
 * Auth is resolved once per request: `route()` primes this cache and the
 * `requireTenant`/`requirePlatform` guard reuses it instead of repeating the
 * session + user + tenant lookups.
 *
 * INVARIANT: the cached auth promise is never mutated during a request. A
 * backend failure (AuthBackendError) is re-thrown instead of being cached as
 * "not authenticated", so infrastructure outages surface as 503.
 */
const authByRequest = new WeakMap<Request, ReturnType<typeof getAuth>>()
function cachedAuth(req: Request) {
  let pending = authByRequest.get(req)
  if (!pending) {
    pending = getAuth(req).catch((error) => {
      if (error instanceof AuthBackendError) throw error
      return null
    })
    authByRequest.set(req, pending)
  }
  return pending
}

export { ApiError } from "./errors"

/**
 * Serialises whatever the route returns — there is no response schema.
 *
 * EXPLICIT CONTRACT: a Prisma field added to a model is therefore exposed to API
 * clients the moment it is selected/include-d. Payloads that carry employee,
 * payroll or billing data must strip sensitive fields before calling ok(), or
 * use an explicit select/mapper. See employees/route.ts for the masking pattern.
 */
export function ok(data: unknown, status = 200) {
  return NextResponse.json(data, { status })
}

export function fail(status: number, message: string, code?: string) {
  return NextResponse.json({ error: message, code }, { status })
}

const MUTATING_METHODS = new Set(["POST", "PUT", "PATCH", "DELETE"])

/**
 * CSRF defense-in-depth. Session cookies are shared across `*.rootdomain`, so
 * a same-site script (e.g. XSS on one tenant subdomain) would otherwise be able
 * to send credentialed writes to another subdomain — SameSite=Lax does not stop
 * those. Browsers always attach `Origin` to mutating requests; when present it
 * must match the request host. Requests with neither Origin nor Referer (CLI,
 * mobile clients, server-to-server) are not cookie-driven browser requests and
 * are allowed through.
 */
export function assertSameOrigin(req: Request) {
  if (!MUTATING_METHODS.has(req.method.toUpperCase())) return
  const host = (req.headers.get("host") || "").split(",")[0].trim().toLowerCase()
  if (!host) return // no host transport (unit-style direct invocation)
  const source = req.headers.get("origin") || req.headers.get("referer")
  // EXPLICIT CONTRACT: origin checking only covers browser clients that send
  // Origin/Referer. Non-browser clients (mobile app, curl, server-to-server)
  // omit them on purpose. CSRF safety for those paths therefore rests on
  // httpOnly + SameSite=lax session cookies — never relax SameSite to "none"
  // without adding a separate CSRF token scheme.
  if (!source) return
  let sourceHost: string
  try {
    sourceHost = new URL(source).host.toLowerCase()
  } catch {
    throw new ApiError(403, "Invalid request origin", "CSRF")
  }
  if (sourceHost !== host) {
    throw new ApiError(403, "Cross-origin request blocked", "CSRF")
  }
}

// wraps a handler; converts thrown ApiError/ZodError into clean responses
export function route<T extends unknown[]>(handler: (req: Request, ...args: T) => Promise<Response>) {
  return async (req: Request, ...args: T): Promise<Response> => {
    try {
      assertSameOrigin(req)
      const auth = await cachedAuth(req)
      if (auth?.kind === "TENANT") {
        return await runWithTenantContext(auth.tenant.id, () => handler(req, ...args))
      }
      return await handler(req, ...args)
    } catch (e) {
      if (e instanceof ApiError) return fail(e.status, e.message, e.code)
      if (e instanceof AuthBackendError) {
        console.error("[api] auth backend unavailable", e.message)
        return fail(503, "Authentication service is temporarily unavailable. Please retry shortly.", "AUTH_BACKEND_UNAVAILABLE")
      }
      if (e instanceof z.ZodError) return fail(422, e.issues[0]?.message || "Invalid input", "VALIDATION")
      console.error("[api]", e)
      return fail(500, "Internal server error", "INTERNAL")
    }
  }
}

let warnedMissingProxyHeader = false

export function clientIp(req: Request): string {
  const configuredHops = Number.parseInt(process.env.TRUSTED_PROXY_HOPS || "0", 10)
  const trustedHops = Number.isFinite(configuredHops) && configuredHops > 0 ? configuredHops : 0
  const forwarded = req.headers.get("x-forwarded-for")
  if (forwarded && trustedHops > 0) {
    const parts = forwarded.split(",").map((part) => part.trim()).filter(Boolean)
    if (parts.length >= trustedHops) return parts[parts.length - trustedHops]
  }
  // X-Real-IP is only meaningful when a trusted proxy sets it. Previously any
  // client could send it and choose its own rate-limit bucket (signup, demo
  // leads, invite accept are IP-keyed).
  const realIp = trustedHops > 0 ? req.headers.get("x-real-ip")?.trim() : null
  if (realIp) return realIp
  if (process.env.NODE_ENV === "production" && !warnedMissingProxyHeader) {
    warnedMissingProxyHeader = true
    console.warn(
      "[api] No client IP header (X-Real-IP / trusted X-Forwarded-For) — rate limits are shared across all clients. Set TRUSTED_PROXY_HOPS and have the proxy send X-Forwarded-For.",
    )
  }
  return "local"
}

// ---------- guards ----------
export async function requirePlatform(req: Request, roles?: readonly string[]): Promise<PlatformCtx> {
  const ctx = await cachedAuth(req)
  if (!ctx) throw new ApiError(401, "Authentication required", "UNAUTHENTICATED")
  if (ctx.kind !== "PLATFORM") throw new ApiError(403, "Platform administration access required", "FORBIDDEN")
  if (roles && !roles.includes(ctx.user.role)) throw new ApiError(403, "Insufficient platform privileges", "FORBIDDEN")
  // Host binding: platform APIs are served only from the admin host. When no
  // virtual-host transport is present (e.g. direct API tests) the legacy
  // behavior applies — in production the Host header always exists.
  const hk = resolveVirtualHost(req)
  if (hk.kind === "tenant" || hk.kind === "www" || hk.kind === "invalid") {
    throw new ApiError(403, "Platform APIs are only served from the admin host", "HOST_MISMATCH")
  }
  return ctx
}

export async function requireTenant(req: Request, perm?: Permission): Promise<TenantCtx> {
  const ctx = await cachedAuth(req)
  if (!ctx) throw new ApiError(401, "Authentication required", "UNAUTHENTICATED")
  if (ctx.kind !== "TENANT") throw new ApiError(403, "Tenant workspace access required", "FORBIDDEN")
  if (perm && !can(ctx.user.role, perm)) throw new ApiError(403, `You do not have permission for this action (${perm})`, "NO_PERMISSION")
  // Plan-module gating: paid modules (payroll processing, ATS, performance,
  // reports/audit, shifts) require a plan that includes them. Trials get
  // everything; ESS payslip reading (payroll:read) is never gated.
  if (perm) {
    const requiredModule = moduleForPermission(perm)
    if (requiredModule) await assertPlanModule(ctx, requiredModule)
  }
  // Host binding: the session is only valid on its own workspace subdomain.
  // A cookie stolen from another host (or a user hopping hosts) is rejected here.
  const hk = resolveVirtualHost(req)
  if (hk.kind === "tenant") {
    assertTenantMatch(ctx, hk.slug)
  } else if (hk.kind === "admin" || hk.kind === "www" || hk.kind === "invalid") {
    throw new ApiError(403, "Workspace APIs are only served from the workspace host", "HOST_MISMATCH")
  }
  // Anti-spoofing: any OTHER tenant identifier supplied by the client must match
  // the server-resolved tenant (host header analog in production subdomain mode).
  let url: URL
  try {
    url = new URL(req.url)
  } catch {
    // Fail closed: an unparseable URL used to skip every anti-spoofing check.
    throw new ApiError(400, "Malformed request URL", "BAD_REQUEST")
  }
  const qSlug = url.searchParams.get("tenantSlug") || url.searchParams.get("workspace")
  if (qSlug) assertTenantMatch(ctx, qSlug)
  const hSlug = req.headers.get("x-tenant-slug")
  if (hSlug) assertTenantMatch(ctx, hSlug)
  return ctx
}

/**
 * Cross-tenant spoofing guard: if the client passes any tenant identifier
 * (slug header/query/param), it must MATCH the server-resolved tenant.
 * The tenantId used for scoping always comes from the session, never the client.
 */
type SubscriptionForGating = {
  status: string
  trialEndsAt: Date | null
  renewsAt: Date | null
  pastDueSince: Date | null
  cancelledAt: Date | null
}

function needsReconcile(sub: SubscriptionForGating, now = new Date()): boolean {
  return Boolean(
    (sub.status === "TRIALING" && sub.trialEndsAt && sub.trialEndsAt <= now) ||
      (sub.status === "ACTIVE" && sub.renewsAt && sub.renewsAt <= now) ||
      (sub.status === "ACTIVE" && sub.cancelledAt && sub.renewsAt && sub.renewsAt <= now) ||
      (sub.status === "PAST_DUE" && sub.pastDueSince && sub.pastDueSince.getTime() + PAST_DUE_GRACE_DAYS * 86_400_000 <= now.getTime()),
  )
}

/**
 * Enforces that the tenant's current plan includes a module. Applies due
 * subscription lifecycle transitions first (trial/renewal expiry) so gating
 * reflects the real state even without a scheduler running.
 */
export async function assertPlanModule(ctx: TenantCtx, moduleKey: string) {
  const load = () => db.subscription.findFirst({ where: { tenantId: ctx.tenant.id }, include: { plan: { select: { code: true, modules: true } } } })
  let sub = await load()
  if (sub && needsReconcile(sub)) {
    await reconcileSubscription(ctx.tenant.id)
    sub = await load()
  }
  const moduleDef = MODULES.find((m) => m.key === moduleKey)
  const modules = effectiveModulesForPlan(sub?.plan?.code ?? null, sub?.status, sub?.plan?.modules)
  // Platform feature flags are kill switches: a disabled module wins over any plan.
  const settings = await getGlobalSettings()
  if (disabledModuleKeys(settings.featureFlags).has(moduleKey)) {
    throw new ApiError(503, `${moduleDef?.name ?? moduleKey} is temporarily disabled by the platform.`, "MODULE_DISABLED")
  }
  if (modules.includes(moduleKey)) return
  const upgrade = cheapestPlanWithModule(moduleKey)
  throw new ApiError(
    402,
    `${moduleDef?.name ?? moduleKey} is not included in your current plan.${upgrade ? ` Upgrade to ${upgrade.name} (₹${upgrade.priceMonthly}/employee/month) to enable it.` : ""}`,
    "PLAN_MODULE_REQUIRED",
  )
}

export function assertTenantMatch(ctx: TenantCtx, clientSlugOrId?: string | null) {
  if (!clientSlugOrId) return
  if (clientSlugOrId !== ctx.tenant.slug && clientSlugOrId !== ctx.tenant.id) {
    throw new ApiError(403, "Workspace mismatch — access denied", "TENANT_MISMATCH")
  }
}

/**
 * Payroll visibility gate: employees hold `payroll:read` ONLY to view their own
 * payslips in ESS. Org-wide payroll data (runs, structures, statutory rules)
 * requires a payroll role. Call after requireTenant on payroll endpoints.
 */
export function assertPayrollStaff(ctx: TenantCtx) {
  if (ctx.user.role === "EMPLOYEE") {
    throw new ApiError(403, "Employees view payslips through self-service only", "NO_PERMISSION")
  }
}

/** Organization-wide payroll aggregates are restricted to payroll staff. */
export function assertPayrollReporter(ctx: TenantCtx) {
  if (!PAYROLL_STAFF_ROLES.has(ctx.user.role)) {
    throw new ApiError(403, "You do not have permission to view organization payroll reports", "NO_PERMISSION")
  }
}

// ---------- validation ----------
export async function parseBody<T extends z.ZodTypeAny>(req: Request, schema: T): Promise<z.infer<T>> {
  let body: unknown
  try { body = await req.json() } catch { throw new ApiError(400, "Invalid JSON body") }
  return schema.parse(body)
}

// ---------- audit ----------
export async function auditPlatform(actor: { email: string; role: string }, action: string, opts?: { entityType?: string; entityId?: string; tenantSlug?: string; meta?: Record<string, unknown> }) {
  await platformDb.platformAuditLog.create({
    data: { actorEmail: actor.email, actorRole: actor.role, action, entityType: opts?.entityType, entityId: opts?.entityId, tenantSlug: opts?.tenantSlug, meta: opts?.meta ? JSON.stringify(opts.meta) : null },
  })
}

export async function auditTenant(tenantId: string, actor: { email: string; role: string }, action: string, opts?: { entityType?: string; entityId?: string; meta?: Record<string, unknown> }) {
  // tenantAuditLog is RLS-protected; on auth paths (e.g. login) no tenant
  // context is active yet, so set it explicitly or Postgres rejects the insert.
  await runWithTenantContext(tenantId, async () => {
    await db.tenantAuditLog.create({
      data: { tenantId, actorEmail: actor.email, actorRole: actor.role, action, entityType: opts?.entityType, entityId: opts?.entityId, meta: opts?.meta ? JSON.stringify(opts.meta) : null },
    })
  })
}

// ---------- notifications (in-app) ----------
export async function notifyTenantUsers(tenantId: string, opts: { toRoles?: string[]; toEmails?: string[]; title: string; body?: string; kind?: string; excludeEmail?: string }) {
  const users = await db.tenantUser.findMany({
    where: {
      tenantId,
      status: "ACTIVE",
      ...(opts.toRoles?.length ? { role: { in: opts.toRoles as ("OWNER" | "HR_ADMIN" | "HR_MANAGER" | "DEPT_MANAGER" | "TEAM_LEAD" | "PAYROLL_ADMIN" | "RECRUITER" | "EMPLOYEE")[] } } : {}),
      ...(opts.toEmails?.length ? { email: { in: opts.toEmails } } : {}),
    },
  })
  const targets = users.filter((u) => u.email !== opts.excludeEmail)
  if (targets.length === 0) return
  await db.notificationMsg.createMany({
    data: targets.map((u) => ({ tenantId, tenantUserId: u.id, title: opts.title, body: opts.body, kind: (opts.kind || "INFO") as "INFO" | "SUCCESS" | "WARNING" | "ERROR" })),
  })
}

// ---------- pagination helper ----------
/**
 * Upper bound for list endpoints. Directory and picker screens request this
 * ceiling so the whole roster is available; anything larger must paginate on
 * the server and surface `total` to the client instead of silently truncating.
 */
export const MAX_PAGE_SIZE = 500

export function pageParams(url: URL, defaultSize = 25) {
  const page = Math.max(1, parseInt(url.searchParams.get("page") || "1") || 1)
  const pageSize = Math.min(MAX_PAGE_SIZE, Math.max(1, parseInt(url.searchParams.get("pageSize") || String(defaultSize)) || defaultSize))
  return { page, pageSize, skip: (page - 1) * pageSize, take: pageSize }
}

/** Validate enum-like query parameters instead of passing arbitrary strings to Prisma. */
export function enumParam<T extends string>(value: string | null, allowed: readonly T[], label: string): T | undefined {
  if (!value) return undefined
  if (!allowed.includes(value as T)) {
    throw new ApiError(422, `${label} must be one of: ${allowed.join(", ")}`, "VALIDATION")
  }
  return value as T
}
