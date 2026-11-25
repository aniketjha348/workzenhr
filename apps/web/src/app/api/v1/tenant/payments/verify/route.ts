import { z } from "zod"
import { platformDb } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody } from "@/lib/server/api"
import { fetchRazorpayPayment, isCapturedPaymentForOrder, verifyPaymentSignature, verifyMockPayment } from "@/lib/server/razorpay"
import { recallPaymentOrder } from "@/lib/server/payment-orders"
import { settlePayment } from "@/lib/server/billing"

const verifySchema = z.object({
  orderId: z.string().min(1),
  paymentId: z.string().min(1),
  signature: z.string().min(1),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "settings:manage")
  const body = await parseBody(req, verifySchema)
  const mockPayment = verifyMockPayment(body.orderId, body.signature)
  if (!mockPayment && !verifyPaymentSignature(body.orderId, body.paymentId, body.signature)) {
    throw new ApiError(400, "Invalid payment signature", "INVALID_SIGNATURE")
  }

  const pending = await recallPaymentOrder(body.orderId)
  if (!pending) throw new ApiError(400, "Order not found or expired. Please start checkout again.", "ORDER_NOT_FOUND")
  if (pending.tenantId !== ctx.tenant.id) throw new ApiError(403, "This order belongs to another workspace", "ORDER_TENANT_MISMATCH")

  if (!mockPayment) {
    const providerPayment = await fetchRazorpayPayment(body.paymentId)
    if (!isCapturedPaymentForOrder(providerPayment, { paymentId: body.paymentId, orderId: body.orderId, amountInr: pending.amount })) {
      throw new ApiError(409, "Payment is not captured or does not match this order", "PAYMENT_NOT_CAPTURED")
    }
  }

  const plan = await platformDb.plan.findUnique({ where: { id: pending.planId } })
  if (!plan) throw new ApiError(409, "The purchased plan is no longer available. Contact support.", "PLAN_GONE")
  if (plan.maxEmployees > 0 && pending.seats > plan.maxEmployees) {
    throw new ApiError(409, `The ${plan.name} plan allows up to ${plan.maxEmployees} employees; this workspace has ${pending.seats}.`, "SEAT_LIMIT")
  }

  const payment = await settlePayment({
    tenantId: pending.tenantId,
    subscriptionId: pending.subscriptionId,
    planId: pending.planId,
    billingCycle: pending.billingCycle,
    amount: pending.amount,
    baseAmount: pending.baseAmount,
    taxJson: pending.taxJson,
    reference: body.paymentId,
    provider: "RAZORPAY",
    description: `Razorpay checkout (${body.orderId}) — ${plan.name}, ${pending.seats} seat(s), ${pending.billingCycle === "ANNUAL" ? "annual" : "monthly"} billing (incl. 18% GST)`,
    orderId: body.orderId,
    actor: { email: ctx.user.email, role: ctx.user.role },
  })

  return ok({ ok: true, payment, message: "Payment verified and subscription activated." }, 201)
})
