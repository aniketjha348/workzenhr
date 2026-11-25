import { isSlugAvailable, validateSlug } from "@/lib/server/provisioning"
import { route, ok, clientIp } from "@/lib/server/api"
import { platformDb } from "@/lib/db"
import { tenantHost } from "@/lib/host"
import { getCache, setCache } from "@/lib/server/redis"
import { checkRateLimit } from "@/lib/server/rate-limit"

// Public endpoint: workspace-address lookup for the signup flow and the
// "find your workspace" locator. High traffic endpoint protected with Redis caching.
export const GET = route(async (req, { params }: { params: Promise<{ slug: string }> }) => {
  const limit = await checkRateLimit(`slug:${clientIp(req)}`, 60, 300)
  if (!limit.success) return ok({ available: false, error: "Too many lookups. Please try again shortly." }, 429)
  const { slug } = await params
  const normalized = slug.toLowerCase().trim()
  if (!normalized) return ok({ available: false, error: "Enter a workspace name" })
  const validationError = validateSlug(normalized)
  if (validationError) return ok({ available: false, error: validationError })

  // Check Redis cache to protect DB from slug enumeration / typing spikes
  const cacheKey = `slug_lookup:${normalized}`
  const cached = await getCache<Record<string, unknown>>(cacheKey)
  if (cached) return ok(cached)

  const available = await isSlugAvailable(normalized)
  const tenant = available ? null : await platformDb.tenant.findFirst({
    where: { slug: normalized, deletedAt: null },
    select: { id: true, name: true, status: true },
  })

  const payload = {
    available,
    error: available ? null : `"${normalized}" is already taken`,
    subdomain: tenantHost(normalized),
    // shown on workspace sign-in pages ("Sign in to …")
    workspaceName: tenant?.status === "SUSPENDED" ? null : tenant?.name ?? null,
    workspaceStatus: tenant?.status ?? null,
  }

  // Cache for 60 seconds
  await setCache(cacheKey, payload, 60)

  return ok(payload)
})
