import { readJson } from "@/lib/server/json"
import { z } from "zod"
import { db, platformDb } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { createRazorpayOrder, getRazorpayConfig } from "@/lib/server/razorpay"
import { rememberPaymentOrder } from "@/lib/server/payment-orders"
import { exceedsOnlinePaymentLimit, MAX_ONLINE_PAYMENT_INR, orderAmountForPlan } from "@/lib/plans"
import { computeGst, gstBreakupJson } from "@/lib/server/gst"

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
  if (!plan.isActive) throw new ApiError(409, "This plan is no longer available", "PLAN_GONE")

  const seats = Math.max(
    1,
    await db.employee.count({
      where: { tenantId: tenant.id, deletedAt: null, employmentStatus: { in: ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] } },
    }),
  )
  if (plan.maxEmployees > 0 && seats > plan.maxEmployees) {
    throw new ApiError(409, `The ${plan.name} plan allows up to ${plan.maxEmployees} employees; this workspace has ${seats}. Reduce headcount or choose a higher plan.`, "SEAT_LIMIT")
  }

  // Pre-tax amount, then GST on top (prices in the catalog are GST-exclusive).
  const baseAmount = orderAmountForPlan(plan, body.billingCycle, seats)
  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tenant.id } })
  const settings = settingsRow ? (readJson<Record<string, unknown>>(settingsRow?.data, {})) : {}
  const buyerState = typeof settings.gstState === "string" ? settings.gstState : null
  const buyerGstin = typeof settings.gstin === "string" ? settings.gstin : null
  const tax = computeGst(baseAmount, buyerState)

  // Free plan: apply directly — no payment instrument involved.
  if (tax.total === 0) {
    if (tenant.subscription) {
      await db.subscription.update({
        where: { id: tenant.subscription.id },
        data: { planId: plan.id, billingCycle: body.billingCycle, status: "ACTIVE", trialEndsAt: null, renewsAt: null, pastDueSince: null, cancelledAt: null },
      })
    }
    if (tenant.status !== "ACTIVE") await platformDb.tenant.update({ where: { id: tenant.id }, data: { status: "ACTIVE" } })
    await auditTenant(tenant.id, ctx.user, "subscription.changed", { entityType: "Plan", entityId: plan.id, meta: { planCode: plan.code, seats, free: true } })
    return ok({ ok: true, free: true, applied: true, planId: plan.id, seats, baseAmount: 0, gst: 0, total: 0 })
  }

  const config = getRazorpayConfig()
  if (body.billingCycle === "ANNUAL") {
    throw new ApiError(
      409,
      "Annual plans are billed via direct contact. Please email support@workzenhr.in to set up annual billing.",
      "ANNUAL_CONTACT_REQUIRED",
    )
  }
  if (exceedsOnlinePaymentLimit(tax.total)) {
    throw new ApiError(
      409,
      `Online checkout supports orders up to ₹${MAX_ONLINE_PAYMENT_INR.toLocaleString("en-IN")}. Please contact support@workzenhr.in for orders above this limit.`,
      "ONLINE_LIMIT_EXCEEDED",
    )
  }
  const order = await createRazorpayOrder({
    amount: tax.total,
    currency: "INR",
    receipt: `rcpt_${tenant.slug}_${Date.now()}`,
    notes: {
      tenantId: tenant.id,
      tenantSlug: tenant.slug,
      subscriptionId: tenant.subscription?.id || "",
      billingCycle: body.billingCycle,
      planId: plan.id,
      seats: String(seats),
      baseAmount: String(tax.baseAmount),
      gst: String(tax.cgst + tax.sgst + tax.igst),
    },
  })

  // Remember the order server-side so verify can bind it to this tenant and
  // charge exactly the amount computed here — never a client-supplied figure.
  await rememberPaymentOrder(order.id, {
    tenantId: tenant.id,
    planId: plan.id,
    billingCycle: body.billingCycle,
    seats,
    amount: tax.total,
    baseAmount: tax.baseAmount,
    taxJson: gstBreakupJson(tax),
    subscriptionId: tenant.subscription?.id,
    createdAt: Date.now(),
  })

  return ok({
    ok: true,
    orderId: order.id,
    amount: order.amount, // paise — Razorpay checkout units
    amountInr: tax.total, // whole rupees, inclusive of GST
    baseAmount: tax.baseAmount,
    gst: { rate: tax.rate, cgst: tax.cgst, sgst: tax.sgst, igst: tax.igst, total: tax.cgst + tax.sgst + tax.igst },
    buyerGstin,
    currency: order.currency,
    keyId: config.keyId,
    receipt: order.receipt,
    seats,
    mock: order.id.startsWith("order_mock_"),
  })
})
