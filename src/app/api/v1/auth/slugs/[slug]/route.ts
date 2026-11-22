import { isSlugAvailable, validateSlug } from "@/lib/server/provisioning"
import { route, ok } from "@/lib/server/api"
import { db } from "@/lib/db"
import { ROOT_DOMAIN, tenantHost } from "@/lib/host"

// Public endpoint: workspace-address lookup for the signup flow and the
// "find your workspace" locator. Existence is public knowledge on a subdomain
// model (the hostname resolves or it does not) — only the name + availability
// are returned, never user data.
export const GET = route(async (_req, { params }: { params: Promise<{ slug: string }> }) => {
  const { slug } = await params
  const normalized = slug.toLowerCase().trim()
  if (!normalized) return ok({ available: false, error: "Enter a workspace name" })
  const validationError = validateSlug(normalized)
  if (validationError) return ok({ available: false, error: validationError })
  const available = await isSlugAvailable(normalized)
  const tenant = available ? null : await db.tenant.findFirst({
    where: { slug: normalized, deletedAt: null },
    select: { name: true, status: true },
  })
  return ok({
    available,
    error: available ? null : `"${normalized}" is already taken`,
    subdomain: tenantHost(normalized),
    // shown on workspace sign-in pages ("Sign in to …")
    workspaceName: tenant?.status === "SUSPENDED" ? null : tenant?.name ?? null,
    workspaceStatus: tenant?.status ?? null,
  })
})
