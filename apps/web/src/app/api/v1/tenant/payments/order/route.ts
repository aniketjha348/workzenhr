import { z } from "zod"
import { db, platformDb } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody } from "@/lib/server/api"
import { createRazorpayOrder, getRazorpayConfig } from "@/lib/server/razorpay"
import { rememberPaymentOrder } from "@/lib/server/payment-orders"
import { orderAmountForPlan } from "@/lib/plans"

const orderSchema = z.object({
  planId: z.string().optional(),
  billingCycle: z.enum(["MONTHLY", "ANNUAL"]).default("MONTHLY"),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "settings:manage")
  const body = await parseBody(req, orderSchema)

  const tenant = await platformDb.tenant.findUnique({
    where: { id: ctx.tenant.id },
    include: { subscription: { include: { plan: true } } },
  })
  if (!tenant) throw new ApiError(404, "Tenant not found")

  // Server-side strict price calculation - NEVER trust client-provided amounts.
  // Plans are priced per employee per month/year — never charge a flat seat price.
  const plan = body.planId
    ? await platformDb.plan.findUnique({ where: { id: body.planId } })
    : tenant.subscription?.plan
  if (!plan) throw new ApiError(400, "Plan not specified or found")

  const seats = Math.max(
    1,
    await db.employee.count({
      where: { tenantId: tenant.id, deletedAt: null, employmentStatus: { in: ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] } },
    }),
  )
  if (plan.maxEmployees > 0 && seats > plan.maxEmployees) {
    throw new ApiError(409, `The ${plan.name} plan allows up to ${plan.maxEmployees} employees; this workspace has ${seats}. Reduce headcount or choose a higher plan.`, "SEAT_LIMIT")
  }
  const amount = orderAmountForPlan(plan, body.billingCycle, seats)

  // Free plan: apply directly — no payment instrument involved.
  if (amount === 0) {
    if (tenant.subscription) {
      await db.subscription.update({
        where: { id: tenant.subscription.id },
        data: { planId: plan.id, billingCycle: body.billingCycle, status: "ACTIVE", trialEndsAt: null, renewsAt: null },
      })
    }
    return ok({ ok: true, free: true, applied: true, planId: plan.id, seats })
  }

  const config = getRazorpayConfig()
  const order = await createRazorpayOrder({
    amount,
    currency: "INR",
    receipt: `rcpt_${tenant.slug}_${Date.now()}`,
    notes: {
      tenantId: tenant.id,
      tenantSlug: tenant.slug,
      subscriptionId: tenant.subscription?.id || "",
      billingCycle: body.billingCycle,
      planId: plan.id,
      seats: String(seats),
    },
  })

  // Remember the order server-side so verify can bind it to this tenant and
  // charge exactly the amount computed here — never a client-supplied figure.
  await rememberPaymentOrder(order.id, {
    tenantId: tenant.id,
    planId: plan.id,
    billingCycle: body.billingCycle,
    seats,
    amount,
    subscriptionId: tenant.subscription?.id,
    createdAt: Date.now(),
  })

  return ok({
    ok: true,
    orderId: order.id,
    amount: order.amount, // paise — Razorpay checkout units
    amountInr: amount, // whole rupees — for display + server-side record
    currency: order.currency,
    keyId: config.keyId,
    receipt: order.receipt,
    seats,
    mock: order.id.startsWith("order_mock_"),
  })
})
