import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, pageParams, enumParam } from "@/lib/server/api"
import { recordFailedPayment, settlePayment } from "@/lib/server/billing"

export const GET = route(async (req) => {
  await requirePlatform(req)
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = enumParam(url.searchParams.get("status"), ["PENDING", "PAID", "FAILED", "REFUNDED"] as const, "status")
  const tenantId = url.searchParams.get("tenantId") || ""
  const where = { ...(status ? { status } : {}), ...(tenantId ? { tenantId } : {}) }
  const [total, payments] = await Promise.all([
    db.payment.count({ where }),
    db.payment.findMany({ where, orderBy: { createdAt: "desc" }, skip, take, include: { tenant: { select: { id: true, slug: true, name: true } } } }),
  ])
  return ok({ total, page, pageSize, payments })
})

const createSchema = z.object({
  tenantId: z.string().min(1),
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
  const reference = body.reference || `manual_${crypto.randomUUID()}`
  const payment = body.status === "PAID"
    ? await settlePayment({
        tenantId: tenant.id,
        amount: body.amount,
        reference,
        provider: body.provider,
        description: body.description,
        actor: { email: admin.user.email, role: admin.user.role },
      })
    : await recordFailedPayment({
        tenantId: tenant.id,
        amount: body.amount,
        reference,
        provider: body.provider,
        description: body.description,
        failureReason: "Recorded as failed (manual entry)",
        actor: { email: admin.user.email, role: admin.user.role },
      })
  return ok({ ok: true, payment }, 201)
})
