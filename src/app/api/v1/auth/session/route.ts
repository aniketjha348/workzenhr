import { getAuth } from "@/lib/server/auth"
import { permissionsFor as rbacPerms, ROLE_LABELS } from "@/lib/rbac"
import { route, ok } from "@/lib/server/api"

export const GET = route(async (req) => {
  const ctx = await getAuth(req)
  if (!ctx) return ok({ authenticated: false, surface: null })
  if (ctx.kind === "PLATFORM") {
    return ok({
      authenticated: true,
      surface: "platform",
      user: { ...ctx.user, roleLabel: ctx.user.role === "SUPER_ADMIN" ? "Super Admin" : ctx.user.role === "SUPPORT" ? "Support Agent" : "Finance" },
    })
  }
  return ok({
    authenticated: true,
    surface: "tenant",
    user: { ...ctx.user, roleLabel: ROLE_LABELS[ctx.user.role as keyof typeof ROLE_LABELS] || ctx.user.role },
    tenant: ctx.tenant,
    permissions: rbacPerms(ctx.user.role),
  })
})
