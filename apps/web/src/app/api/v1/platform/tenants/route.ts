import { passwordSchema } from "@/lib/password-policy"
import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform, pageParams, enumParam } from "@/lib/server/api"
import { provisionTenant, validateSlug } from "@/lib/server/provisioning"

const createSchema = z.object({
  name: z.string().min(2).max(80),
  slug: z.string().min(2).max(30),
  ownerName: z.string().min(2).max(80),
  ownerEmail: z.string().email(),
  ownerPhone: z.string().optional(),
  companySize: z.string().optional(),
  industry: z.string().optional(),
  password: passwordSchema,
  planCode: z.string().trim().min(2).max(30).transform((value) => value.toUpperCase()),
  trial: z.boolean().default(true),
})

export const GET = route(async (req) => {
  await requirePlatform(req)
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const q = url.searchParams.get("q") || ""
  const status = enumParam(url.searchParams.get("status"), ["TRIALING", "ACTIVE", "SUSPENDED", "DELETED"] as const, "status")

  const where = {
    AND: [
      status ? { status } : {},
      q ? { OR: [{ name: { contains: q } }, { slug: { contains: q } }, { ownerEmail: { contains: q } }] } : {},
    ],
  }
  const [total, tenants] = await Promise.all([
    db.tenant.count({ where }),
    db.tenant.findMany({
      where, orderBy: { createdAt: "desc" }, skip, take,
      include: { subscription: { include: { plan: true } } },
    }),
  ])

  const empCounts = await db.employee.groupBy({ by: ["tenantId"], _count: { _all: true } })
  const userCounts = await db.tenantUser.groupBy({ by: ["tenantId"], _count: { _all: true } })
  const empMap = new Map(empCounts.map((r) => [r.tenantId, r._count._all]))
  const userMap = new Map(userCounts.map((r) => [r.tenantId, r._count._all]))

  return ok({
    total, page, pageSize,
    tenants: tenants.map((t) => {
      let leadMeta: any = {}
      try { leadMeta = JSON.parse(t.settings || "{}") } catch {}
      return {
        id: t.id, slug: t.slug, name: t.name, status: t.status,
        ownerEmail: t.ownerEmail, ownerName: t.ownerName,
        ownerPhone: leadMeta.ownerPhone || null,
        companySize: leadMeta.companySize || null,
        industry: leadMeta.industry || null,
        primaryFocus: leadMeta.primaryFocus || null,
        leadStatus: leadMeta.leadStatus || (t.status === "TRIALING" ? "NEW_TRIAL" : "ACTIVE"),
        createdAt: t.createdAt, provisionedAt: t.provisionedAt,
        plan: t.subscription?.plan.name ?? null, planCode: t.subscription?.plan.code ?? null,
        subscriptionStatus: t.subscription?.status ?? null,
        billingCycle: t.subscription?.billingCycle ?? null,
        trialEndsAt: t.subscription?.trialEndsAt ?? null,
        renewsAt: t.subscription?.renewsAt ?? null,
        employees: empMap.get(t.id) || 0, users: userMap.get(t.id) || 0,
      }
    }),
  })
})

export const POST = route(async (req) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const body = await parseBody(req, createSchema)
  const slugError = validateSlug(body.slug)
  if (slugError) throw new ApiError(422, slugError, "INVALID_SLUG")

  const plan = await db.plan.findUnique({ where: { code: body.planCode } })
  if (!plan || !plan.isActive) throw new ApiError(422, "Selected plan is not available", "INVALID_PLAN")

  const result = await provisionTenant({
    name: body.name, slug: body.slug, ownerName: body.ownerName,
    ownerEmail: body.ownerEmail, ownerPhone: body.ownerPhone,
    companySize: body.companySize, industry: body.industry,
    password: body.password, planCode: plan.code, trial: body.trial,
  })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "tenant.created", {
    entityType: "Tenant", entityId: result.tenantId, tenantSlug: result.slug, meta: { planCode: body.planCode },
  })
  return ok({ ok: true, ...result, message: `Workspace provisioned at ${result.slug}.workzenhr.in` }, 201)
})
