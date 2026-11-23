import { getAuth, resolveVirtualHost } from "@/lib/server/auth"
import { permissionsFor as rbacPerms, ROLE_LABELS } from "@/lib/rbac"
import { route, ok } from "@/lib/server/api"
import { db } from "@/lib/db"
import { effectiveModulesForPlan } from "@/lib/plans"

/**
 * Session introspection, host-bound. A session is only reported for the host
 * it belongs to — exactly like production subdomains, where each workspace
 * sees its own session state:
 *   - platform session → visible on admin host + marketing site
 *   - tenant session   → visible on its own workspace host + marketing site
 * Visiting another workspace's host always renders unauthenticated.
 */
export const GET = route(async (req) => {
  const ctx = await getAuth(req)
  if (!ctx) return ok({ authenticated: false, surface: null })

  const host = resolveVirtualHost(req)

  // Host-binding rules (only enforced when a virtual host is transported).
  if (host.kind === "tenant") {
    // On a workspace host, only a session of THAT workspace is valid.
    if (ctx.kind !== "TENANT" || ctx.tenant.slug !== host.slug) {
      return ok({ authenticated: false, surface: null })
    }
  }

  if (ctx.kind === "PLATFORM") {
    return ok({
      authenticated: true,
      surface: "platform",
      user: { ...ctx.user, roleLabel: ctx.user.role === "SUPER_ADMIN" ? "Super Admin" : ctx.user.role === "SUPPORT" ? "Support Agent" : "Finance" },
    })
  }
  const sub = await db.subscription.findFirst({
    where: { tenantId: ctx.tenant.id },
    include: { plan: { select: { code: true, name: true } } },
  })
  return ok({
    authenticated: true,
    surface: "tenant",
    user: { ...ctx.user, roleLabel: ROLE_LABELS[ctx.user.role as keyof typeof ROLE_LABELS] || ctx.user.role },
    tenant: ctx.tenant,
    plan: sub
      ? {
          code: sub.plan.code,
          name: sub.plan.name,
          status: sub.status,
          billingCycle: sub.billingCycle,
          renewsAt: sub.renewsAt,
          trialEndsAt: sub.trialEndsAt,
          modules: effectiveModulesForPlan(sub.plan.code, sub.status),
        }
      : null,
    permissions: rbacPerms(ctx.user.role),
  })
})
