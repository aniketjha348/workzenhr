import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody } from "@/lib/server/api"
import { createRazorpayOrder, getRazorpayConfig, isRazorpayMockMode } from "@/lib/server/razorpay"
import { rememberPaymentOrder } from "@/lib/server/payment-orders"
import { gstBreakupJson, reverseGst } from "@/lib/server/gst"

const orderSchema = z.object({
  tenantId: z.string().min(1),
  amount: z.number().int().min(1), // in INR
  currency: z.string().default("INR"),
  receipt: z.string().optional(),
  description: z.string().optional(),
})

export const POST = route(async (req) => {
  await requirePlatform(req, ["SUPER_ADMIN", "FINANCE"])
  const body = await parseBody(req, orderSchema)

  const tenant = await db.tenant.findUnique({
    where: { id: body.tenantId },
    include: { subscription: { include: { plan: true } } },
  })
  if (!tenant) throw new ApiError(404, "Tenant not found")

  if (isRazorpayMockMode()) {
    throw new ApiError(409, "Manual platform orders require real Razorpay credentials", "MANUAL_SETTLEMENT_ONLY")
  }

  const config = getRazorpayConfig()
  const order = await createRazorpayOrder({
    amount: body.amount,
    currency: body.currency,
    receipt: body.receipt || `rcpt_${tenant.slug}_${Date.now()}`,
    notes: {
      tenantId: tenant.id,
      tenantSlug: tenant.slug,
      subscriptionId: tenant.subscription?.id || "",
      description: body.description || `Payment for ${tenant.name}`,
    },
  })

  const tax = reverseGst(body.amount)
  await rememberPaymentOrder(order.id, {
    tenantId: tenant.id,
    planId: tenant.subscription?.planId || tenant.subscription?.plan?.id || "",
    billingCycle: tenant.subscription?.billingCycle === "ANNUAL" ? "ANNUAL" : "MONTHLY",
    seats: 1,
    amount: body.amount,
    baseAmount: tax.baseAmount,
    taxJson: gstBreakupJson(tax),
    subscriptionId: tenant.subscription?.id,
    createdAt: Date.now(),
  })

  return ok(
    {
      ok: true,
      orderId: order.id,
      amount: order.amount,
      currency: order.currency,
      keyId: config.keyId,
      receipt: order.receipt,
      tenant: { id: tenant.id, name: tenant.name, slug: tenant.slug },
    },
    201
  )
})
