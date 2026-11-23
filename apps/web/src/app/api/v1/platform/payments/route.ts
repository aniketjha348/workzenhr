import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform, pageParams } from "@/lib/server/api"

export const GET = route(async (req) => {
  await requirePlatform(req)
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = url.searchParams.get("status") || ""
  const tenantId = url.searchParams.get("tenantId") || ""
  const where = { ...(status ? { status } : {}), ...(tenantId ? { tenantId } : {}) }
  const [total, payments] = await Promise.all([
    db.payment.count({ where }),
    db.payment.findMany({
      where, orderBy: { createdAt: "desc" }, skip, take,
      include: { tenant: { select: { id: true, slug: true, name: true } } },
    }),
  ])
  return ok({ total, page, pageSize, payments })
})

// record a payment (e.g. manual/offline settlement). Razorpay integration is a
// provider abstraction — this endpoint is provider-agnostic on purpose.
const createSchema = z.object({
  tenantId: z.string().min(1),
  subscriptionId: z.string().optional(),
  amount: z.number().int().min(1),
  status: z.enum(["PAID", "FAILED"]).default("PAID"),
  provider: z.enum(["MANUAL", "RAZORPAY"]).default("MANUAL"),
  reference: z.string().max(100).optional(),
  description: z.string().max(200).optional(),
})

export const POST = route(async (req) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN", "FINANCE"])
  const body = await parseBody(req, createSchema)
  const tenant = await db.tenant.findUnique({ where: { id: body.tenantId } })
  if (!tenant) throw new ApiError(404, "Tenant not found")

  const seq = (await db.payment.count()) + 1
  const invoiceNumber = `INV-${new Date().getFullYear()}-${String(seq).padStart(4, "0")}`

  const payment = await db.payment.create({
    data: {
      tenantId: tenant.id,
      subscriptionId: body.subscriptionId || tenant.id && (await db.subscription.findUnique({ where: { tenantId: tenant.id } }))?.id,
      invoiceNumber,
      amount: body.amount,
      status: body.status,
      provider: body.provider,
      reference: body.reference,
      description: body.description,
      paidAt: body.status === "PAID" ? new Date() : null,
      failureReason: body.status === "FAILED" ? "Recorded as failed (manual entry)" : null,
    },
  })

  // settle subscription when a payment is recorded as paid
  if (body.status === "PAID") {
    const sub = await db.subscription.findUnique({ where: { tenantId: tenant.id } })
    if (sub && (sub.status === "PAST_DUE" || sub.status === "TRIALING")) {
      const renewsAt = new Date()
      renewsAt.setMonth(renewsAt.getMonth() + (sub.billingCycle === "ANNUAL" ? 12 : 1))
      await db.subscription.update({ where: { id: sub.id }, data: { status: "ACTIVE", renewsAt, trialEndsAt: null } })
      if (tenant.status === "TRIALING") await db.tenant.update({ where: { id: tenant.id }, data: { status: "ACTIVE" } })
    }
  }
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, body.status === "PAID" ? "payment.recorded" : "payment.failed_recorded", { entityType: "Payment", entityId: payment.id, tenantSlug: tenant.slug, meta: { invoiceNumber, amount: body.amount } })
  return ok({ ok: true, payment }, 201)
})
