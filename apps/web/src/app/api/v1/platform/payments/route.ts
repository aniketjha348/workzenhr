import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, pageParams, enumParam } from "@/lib/server/api"
import { recordFailedPayment, settlePayment } from "@/lib/server/billing"
import { computeGst, gstBreakupJson, reverseGst } from "@/lib/server/gst"
import { PLATFORM_FINANCE_ROLES } from "@/lib/platform-roles"

export const GET = route(async (req) => {
  // Payment records are financial data, not general support reading.
  await requirePlatform(req, PLATFORM_FINANCE_ROLES)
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
  /** Total settled amount, inclusive of GST. */
  amount: z.number().int().min(1),
  /** Optional pre-tax amount; derived from the total when omitted. */
  baseAmount: z.number().int().min(0).optional(),
  placeOfSupply: z.string().max(2).optional(),
  buyerGstin: z.string().max(20).optional(),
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
  const tax = body.baseAmount != null
    ? computeGst(body.baseAmount, body.placeOfSupply)
    : reverseGst(body.amount, body.placeOfSupply)
  // The recorded amount is the settled total; if a pre-tax base is supplied the
  // two must agree, otherwise the invoice would not add up.
  if (body.baseAmount != null && body.amount !== tax.total) {
    throw new ApiError(422, `Amount ${body.amount} does not equal base ${tax.baseAmount} + GST ${tax.total - tax.baseAmount}. Send the GST-inclusive total.`, "AMOUNT_GST_MISMATCH")
  }
  const payment = body.status === "PAID"
    ? await settlePayment({
        tenantId: tenant.id,
        amount: body.amount,
        baseAmount: tax.baseAmount,
        taxJson: gstBreakupJson(tax),
        buyerGstin: body.buyerGstin,
        placeOfSupply: tax.placeOfSupply,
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
