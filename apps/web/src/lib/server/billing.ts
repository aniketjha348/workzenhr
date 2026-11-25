import { randomUUID } from "node:crypto"
import type { PaymentOrder } from "@prisma/client"
import { platformDb } from "@/lib/db"
import { ApiError } from "@/lib/server/api"

interface SettlementInput {
  tenantId: string
  amount: number
  reference: string
  provider: "RAZORPAY" | "MANUAL"
  description?: string
  paidAt?: Date
  orderId?: string
  planId?: string
  billingCycle?: "MONTHLY" | "ANNUAL"
  subscriptionId?: string
  actor: { email: string; role: string }
}

function invoiceNumber(slug: string): string {
  return `INV-${new Date().getFullYear()}-${slug.toUpperCase()}-${randomUUID().slice(0, 8).toUpperCase()}`
}

export async function settlePayment(input: SettlementInput) {
  try {
    return await platformDb.$transaction(async (tx) => {
      let order: PaymentOrder | null = null
      if (input.orderId) {
        order = await tx.paymentOrder.findUnique({ where: { orderId: input.orderId } })
        if (!order || order.expiresAt < new Date()) throw new ApiError(400, "Order not found or expired", "ORDER_NOT_FOUND")
        if (order.tenantId !== input.tenantId) throw new ApiError(403, "Order belongs to another workspace", "ORDER_TENANT_MISMATCH")
        if (order.amount !== input.amount) throw new ApiError(400, "Paid amount does not match the order", "AMOUNT_MISMATCH")
        const existingOrderPayment = await tx.payment.findUnique({ where: { providerOrderId: order.orderId } })
        if (existingOrderPayment) return existingOrderPayment
      }

      const existing = await tx.payment.findUnique({ where: { reference: input.reference } })
      if (existing) {
        // A failed/pending attempt with the same provider reference must not
        // short-circuit a later captured settlement.
        if (existing.status !== "PAID" || existing.tenantId !== input.tenantId || existing.amount !== input.amount) {
          throw new ApiError(409, "Payment reference conflicts with an existing record", "PAYMENT_REFERENCE_CONFLICT")
        }
        return existing
      }

      if (order) {
        const claimed = await tx.paymentOrder.updateMany({
          where: { orderId: order.orderId, tenantId: order.tenantId, consumedAt: null },
          data: { consumedAt: new Date() },
        })
        if (claimed.count !== 1) {
          const existingOrderPayment = await tx.payment.findUnique({ where: { providerOrderId: order.orderId } })
          if (existingOrderPayment) return existingOrderPayment
          throw new ApiError(409, "Order is already being settled", "ORDER_ALREADY_SETTLED")
        }
      }

      const tenantId = order?.tenantId ?? input.tenantId
      const tenant = await tx.tenant.findUnique({ where: { id: tenantId }, include: { subscription: true } })
      if (!tenant) throw new ApiError(404, "Tenant not found")
      if (!tenant.subscription) throw new ApiError(409, "No subscription found for this workspace", "NO_SUBSCRIPTION")

      const planId = order?.planId ?? input.planId
      const plan = planId ? await tx.plan.findUnique({ where: { id: planId } }) : null
      if (planId && (!plan || !plan.isActive)) throw new ApiError(409, "The purchased plan is no longer available", "PLAN_GONE")

      const now = input.paidAt ?? new Date()
      const payment = await tx.payment.create({
        data: {
          tenantId: tenant.id,
          subscriptionId: order?.subscriptionId || input.subscriptionId || tenant.subscription.id,
          invoiceNumber: invoiceNumber(tenant.slug),
          amount: order?.amount ?? input.amount,
          currency: "INR",
          status: "PAID",
          provider: input.provider,
          reference: input.reference,
          providerOrderId: order?.orderId,
          description: input.description,
          paidAt: now,
        },
      })

      const billingCycle = order?.billingCycle ?? input.billingCycle ?? tenant.subscription.billingCycle
      const base = tenant.subscription.renewsAt && tenant.subscription.renewsAt > now ? tenant.subscription.renewsAt : now
      const monthsToAdd = billingCycle === "ANNUAL" ? 12 : 1
      const renewsAt = new Date(Date.UTC(base.getUTCFullYear(), base.getUTCMonth() + monthsToAdd, 1))
      const lastDay = new Date(Date.UTC(renewsAt.getUTCFullYear(), renewsAt.getUTCMonth() + 1, 0)).getUTCDate()
      renewsAt.setUTCDate(Math.min(base.getUTCDate(), lastDay))
      await tx.subscription.update({
        where: { id: tenant.subscription.id },
        data: { ...(plan ? { planId: plan.id } : {}), billingCycle, status: "ACTIVE", renewsAt, trialEndsAt: null },
      })
      if (tenant.status === "TRIALING") await tx.tenant.update({ where: { id: tenant.id }, data: { status: "ACTIVE" } })
      await tx.platformAuditLog.create({
        data: {
          actorEmail: input.actor.email,
          actorRole: input.actor.role,
          action: "payment.settled",
          entityType: "Payment",
          entityId: payment.id,
          tenantSlug: tenant.slug,
          meta: JSON.stringify({ amount: payment.amount, reference: input.reference, orderId: order?.orderId, planId: plan?.id }),
        },
      })
      return payment
    })
  } catch (error) {
    if ((error as { code?: string }).code === "P2002") {
      const existing = input.orderId
        ? await platformDb.payment.findUnique({ where: { providerOrderId: input.orderId } })
        : await platformDb.payment.findUnique({ where: { reference: input.reference } })
      if (existing) return existing
    }
    throw error
  }
}

export async function recordFailedPayment(input: {
  tenantId: string
  amount: number
  reference: string
  provider: "RAZORPAY" | "MANUAL"
  description?: string
  failureReason?: string
  actor: { email: string; role: string }
}) {
  try {
    return await platformDb.$transaction(async (tx) => {
      const existing = await tx.payment.findUnique({ where: { reference: input.reference } })
      if (existing) return existing
      const tenant = await tx.tenant.findUnique({ where: { id: input.tenantId }, include: { subscription: true } })
      if (!tenant) throw new ApiError(404, "Tenant not found")
      const payment = await tx.payment.create({
        data: {
          tenantId: tenant.id,
          subscriptionId: tenant.subscription?.id,
          invoiceNumber: invoiceNumber(tenant.slug),
          amount: input.amount,
          currency: "INR",
          status: "FAILED",
          provider: input.provider,
          reference: input.reference,
          description: input.description,
          failureReason: input.failureReason?.slice(0, 500),
          paidAt: null,
        },
      })
      await tx.platformAuditLog.create({
        data: {
          actorEmail: input.actor.email,
          actorRole: input.actor.role,
          action: "payment.failed",
          entityType: "Payment",
          entityId: payment.id,
          tenantSlug: tenant.slug,
          meta: JSON.stringify({ amount: input.amount, reference: input.reference }),
        },
      })
      return payment
    })
  } catch (error) {
    if ((error as { code?: string }).code === "P2002") {
      const existing = await platformDb.payment.findUnique({ where: { reference: input.reference } })
      if (existing) return existing
    }
    throw error
  }
}
