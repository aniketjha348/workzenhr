import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { verifyPaymentSignature, verifyMockPayment } from "@/lib/server/razorpay"
import { recallPaymentOrder, forgetPaymentOrder } from "@/lib/server/payment-orders"

const verifySchema = z.object({
  orderId: z.string().min(1),
  paymentId: z.string().min(1),
  signature: z.string().min(1),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "settings:manage")
  const body = await parseBody(req, verifySchema)

  // Verify checkout signature (real HMAC, or explicit mock-mode confirmation).
  const isValid = verifyPaymentSignature(body.orderId, body.paymentId, body.signature) || verifyMockPayment(body.orderId, body.signature)
  if (!isValid) {
    throw new ApiError(400, "Invalid payment signature", "INVALID_SIGNATURE")
  }

  // Idempotency check — scoped to this tenant.
  const existing = await db.payment.findFirst({ where: { tenantId: ctx.tenant.id, reference: body.paymentId } })
  if (existing) {
    return ok({ ok: true, payment: existing, message: "Payment already recorded" })
  }

  // The order must have been created by THIS workspace, and the charged amount
  // is the one computed server-side at order creation — never recomputed from a
  // possibly-changed subscription, and never taken from the client.
  const pending = await recallPaymentOrder(body.orderId)
  if (!pending) {
    throw new ApiError(400, "Order not found or expired. Please start checkout again.", "ORDER_NOT_FOUND")
  }
  if (pending.tenantId !== ctx.tenant.id) {
    throw new ApiError(403, "This order belongs to another workspace", "ORDER_TENANT_MISMATCH")
  }

  const tenant = await db.tenant.findUnique({
    where: { id: ctx.tenant.id },
    include: { subscription: { include: { plan: true } } },
  })
  if (!tenant) throw new ApiError(404, "Tenant not found")
  if (!tenant.subscription) throw new ApiError(409, "No subscription found for this workspace", "NO_SUBSCRIPTION")

  const plan = await db.plan.findUnique({ where: { id: pending.planId } })
  if (!plan) throw new ApiError(409, "The purchased plan is no longer available. Contact support.", "PLAN_GONE")
  if (plan.maxEmployees > 0 && pending.seats > plan.maxEmployees) {
    throw new ApiError(409, `The ${plan.name} plan allows up to ${plan.maxEmployees} employees; this workspace has ${pending.seats}.`, "SEAT_LIMIT")
  }

  const expected = pending.amount
  const seq = (await db.payment.count({ where: { tenantId: tenant.id } })) + 1
  const invoiceNumber = `INV-${new Date().getFullYear()}-${tenant.slug.toUpperCase()}-${String(seq).padStart(4, "0")}`

  const payment = await db.payment.create({
    data: {
      tenantId: tenant.id,
      subscriptionId: tenant.subscription.id,
      invoiceNumber,
      amount: expected,
      currency: "INR",
      status: "PAID",
      provider: "RAZORPAY",
      reference: body.paymentId,
      description: `Razorpay checkout (${body.orderId}) — ${plan.name}, ${pending.seats} seat(s), ${pending.billingCycle === "ANNUAL" ? "annual" : "monthly"} billing`,
      paidAt: new Date(),
    },
  })

  // Every verified payment activates the subscription, applies the purchased
  // plan/cycle (handles upgrades and downgrades) and extends the renewal date
  // from the later of now / current renewal (so early renewals don't lose time).
  const now = new Date()
  const base = tenant.subscription.renewsAt && tenant.subscription.renewsAt > now ? tenant.subscription.renewsAt : now
  const renewsAt = new Date(base)
  renewsAt.setMonth(renewsAt.getMonth() + (pending.billingCycle === "ANNUAL" ? 12 : 1))
  await db.subscription.update({
    where: { id: tenant.subscription.id },
    data: { planId: plan.id, billingCycle: pending.billingCycle, status: "ACTIVE", renewsAt, trialEndsAt: null },
  })
  if (tenant.status === "TRIALING") {
    await db.tenant.update({ where: { id: tenant.id }, data: { status: "ACTIVE" } })
  }

  // Consume the pending order so it can't be replayed with a different paymentId.
  await forgetPaymentOrder(body.orderId)

  await auditTenant(tenant.id, { email: ctx.user.email, role: ctx.user.role }, "payment.checkout_verified", {
    entityType: "Payment",
    entityId: payment.id,
    meta: { invoiceNumber, paymentId: body.paymentId, orderId: body.orderId, amount: expected, seats: pending.seats, planId: plan.id },
  })

  return ok({ ok: true, payment, message: "Payment verified and subscription activated." }, 201)
})
