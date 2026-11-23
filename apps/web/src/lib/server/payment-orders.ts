// ---------------------------------------------------------------------------
// Server-side pending payment orders.
// Every Razorpay order (real or mock) is remembered here at creation time so
// verification can bind the order to its tenant and charge exactly the
// SERVER-computed amount — never a client-supplied figure, never a recomputed
// one from a possibly-changed subscription. Backed by Redis with an in-memory
// fallback (see redis.ts); entries expire after 24 hours.
// ---------------------------------------------------------------------------
import { getCache, setCache, deleteCache } from "./redis"

export interface PendingPaymentOrder {
  tenantId: string
  planId: string
  billingCycle: "MONTHLY" | "ANNUAL"
  seats: number
  /** Amount in INR (rupees), computed server-side at order creation. */
  amount: number
  subscriptionId?: string
  createdAt: number
}

const key = (orderId: string) => `rzp:order:${orderId}`
const TTL_SECONDS = 24 * 60 * 60

export async function rememberPaymentOrder(orderId: string, order: PendingPaymentOrder): Promise<void> {
  await setCache(key(orderId), order, TTL_SECONDS)
}

export async function recallPaymentOrder(orderId: string): Promise<PendingPaymentOrder | null> {
  return getCache<PendingPaymentOrder>(key(orderId))
}

export async function forgetPaymentOrder(orderId: string): Promise<void> {
  await deleteCache(key(orderId))
}
