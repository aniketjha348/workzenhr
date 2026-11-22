import { isSlugAvailable, validateSlug } from "@/lib/server/provisioning"
import { route, ok } from "@/lib/server/api"

// Public endpoint: subdomain availability check for signup + admin create flows
export const GET = route(async (_req, { params }: { params: Promise<{ slug: string }> }) => {
  const { slug } = await params
  const normalized = slug.toLowerCase().trim()
  if (!normalized) return ok({ available: false, error: "Enter a subdomain" })
  const validationError = validateSlug(normalized)
  if (validationError) return ok({ available: false, error: validationError })
  const available = await isSlugAvailable(normalized)
  return ok({ available, error: available ? null : `"${normalized}" is already taken`, subdomain: `${normalized}.meridianhr.io` })
})
