// Durable server-side payment orders. Verification and webhook settlement bind
// to this snapshot instead of trusting client values or process-local cache.
import { platformDb } from "@/lib/db"

export interface PendingPaymentOrder {
  tenantId: string
  planId: string
  billingCycle: "MONTHLY" | "ANNUAL"
  seats: number
  amount: number
  subscriptionId?: string
  createdAt: number
}

const TTL_MS = 24 * 60 * 60 * 1000

export async function rememberPaymentOrder(orderId: string, order: PendingPaymentOrder): Promise<void> {
  await platformDb.paymentOrder.create({
    data: {
      orderId,
      tenantId: order.tenantId,
      planId: order.planId,
      billingCycle: order.billingCycle,
      seats: order.seats,
      amount: order.amount,
      subscriptionId: order.subscriptionId,
      createdAt: new Date(order.createdAt),
      expiresAt: new Date(order.createdAt + TTL_MS),
    },
  })
}

export async function recallPaymentOrder(orderId: string): Promise<PendingPaymentOrder | null> {
  const order = await platformDb.paymentOrder.findFirst({ where: { orderId, expiresAt: { gt: new Date() } } })
  if (!order) return null
  return {
    tenantId: order.tenantId,
    planId: order.planId,
    billingCycle: order.billingCycle,
    seats: order.seats,
    amount: order.amount,
    subscriptionId: order.subscriptionId ?? undefined,
    createdAt: order.createdAt.getTime(),
  }
}
