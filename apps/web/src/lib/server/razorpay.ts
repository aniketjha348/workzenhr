import crypto from "crypto"
import { APP_ENV } from "./env"

export interface RazorpayConfig {
  keyId: string
  keySecret: string
  webhookSecret: string
}

/**
 * Credentials come from the environment only — never from hardcoded fallbacks.
 * Sandbox/mock mode must be opted into explicitly with RAZORPAY_MOCK=true
 * (or be a non-production run with no keys configured), so a misconfigured
 * production deployment fails closed instead of accepting forged signatures.
 */
export function getRazorpayConfig(): RazorpayConfig {
  return {
    keyId: process.env.RAZORPAY_KEY_ID || process.env.NEXT_PUBLIC_RAZORPAY_KEY_ID || "",
    keySecret: process.env.RAZORPAY_KEY_SECRET || "",
    webhookSecret: process.env.RAZORPAY_WEBHOOK_SECRET || "",
  }
}

export function isRazorpayMockMode(): boolean {
  // Mock signatures must never activate a paid subscription in production.
  const isProduction = process.env.NODE_ENV === "production" || APP_ENV === "production"
  if (isProduction) return false
  if (process.env.RAZORPAY_MOCK === "true") return true
  if (process.env.RAZORPAY_MOCK === "false") return false
  const { keyId, keySecret } = getRazorpayConfig()
  return !keyId || !keySecret
}

export interface CreateOrderParams {
  amount: number // in INR (will be converted to paise)
  currency?: string
  receipt?: string
  notes?: Record<string, string>
}

export interface RazorpayOrderResponse {
  id: string
  entity: string
  amount: number
  amount_paid: number
  amount_due: number
  currency: string
  receipt: string | null
  status: string
  attempts: number
  notes: Record<string, string>
  created_at: number
}

/**
 * Creates a Razorpay order via the Razorpay API. Without configured keys the
 * order is simulated (clearly marked `mock: true`) so local demos still work.
 */
export async function createRazorpayOrder(params: CreateOrderParams): Promise<RazorpayOrderResponse> {
  const config = getRazorpayConfig()
  // Razorpay requires amounts in paise (1 INR = 100 paise)
  const amountInPaise = Math.round(params.amount * 100)
  const currency = params.currency || "INR"
  const receipt = params.receipt || `order_rcpt_${Date.now()}`
  const notes = params.notes || {}

  if (config.keyId && config.keySecret) {
    const auth = Buffer.from(`${config.keyId}:${config.keySecret}`).toString("base64")
    const controller = new AbortController()
    const timeoutId = setTimeout(() => controller.abort(), 8000)

    try {
      const response = await fetch("https://api.razorpay.com/v1/orders", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Basic ${auth}`,
        },
        body: JSON.stringify({ amount: amountInPaise, currency, receipt, notes }),
        signal: controller.signal,
      })
      if (!response.ok) {
        const detail = await response.text().catch(() => "")
        throw new Error(`Razorpay order failed (${response.status}): ${detail.slice(0, 200)}`)
      }
      return (await response.json()) as RazorpayOrderResponse
    } finally {
      clearTimeout(timeoutId)
    }
  }

  if (!isRazorpayMockMode()) {
    throw new Error("Razorpay is not configured (missing RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET)")
  }

  // Simulated order for local/demo use. Payment verification only accepts
  // mock signatures while mock mode is active.
  const rand = Math.random().toString(36).substring(2, 10)
  return {
    id: `order_mock_${rand}`,
    entity: "order",
    amount: amountInPaise,
    amount_paid: 0,
    amount_due: amountInPaise,
    currency,
    receipt,
    status: "created",
    attempts: 0,
    notes,
    created_at: Math.floor(Date.now() / 1000),
  }
}

export interface RazorpayPaymentResponse {
  id: string
  order_id: string
  status: string
  amount: number
  amount_paid: number
  currency: string
}

/** Fetches the provider's payment record so checkout never trusts client status. */
export async function fetchRazorpayPayment(paymentId: string): Promise<RazorpayPaymentResponse> {
  const config = getRazorpayConfig()
  if (!config.keyId || !config.keySecret) throw new Error("Razorpay is not configured (missing RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET)")
  const auth = Buffer.from(`${config.keyId}:${config.keySecret}`).toString("base64")
  const response = await fetch(`https://api.razorpay.com/v1/payments/${encodeURIComponent(paymentId)}`, {
    headers: { Authorization: `Basic ${auth}` },
    signal: AbortSignal.timeout(8000),
  })
  if (!response.ok) {
    const detail = await response.text().catch(() => "")
    throw new Error(`Razorpay payment lookup failed (${response.status}): ${detail.slice(0, 200)}`)
  }
  return (await response.json()) as RazorpayPaymentResponse
}

export function isCapturedPaymentForOrder(
  payment: RazorpayPaymentResponse,
  expected: { paymentId: string; orderId: string; amountInr: number },
): boolean {
  return payment.id === expected.paymentId
    && payment.order_id === expected.orderId
    && payment.status === "captured"
    && payment.amount === expected.amountInr * 100
    && payment.amount_paid === expected.amountInr * 100
    && payment.currency === "INR"
}

/**
 * Verifies Razorpay checkout payment signature:
 * HMAC SHA256(order_id + "|" + payment_id, key_secret) === signature
 */
export function verifyPaymentSignature(orderId: string, paymentId: string, signature: string): boolean {
  const config = getRazorpayConfig()
  if (!config.keySecret || !signature) return false
  try {
    const expected = crypto
      .createHmac("sha256", config.keySecret)
      .update(`${orderId}|${paymentId}`)
      .digest("hex")
    const a = Buffer.from(expected)
    const b = Buffer.from(signature)
    return a.length === b.length && crypto.timingSafeEqual(a, b)
  } catch {
    return false
  }
}

/** Mock-mode checkout confirmation for local demos only. */
export function verifyMockPayment(orderId: string, signature: string): boolean {
  return isRazorpayMockMode() && orderId.startsWith("order_mock_") && signature === "mock_signature"
}

/**
 * Verifies incoming Razorpay webhook signature:
 * HMAC SHA256(rawBody, webhook_secret) === signature
 */
export function verifyWebhookSignature(rawBody: string, signature: string): boolean {
  const config = getRazorpayConfig()
  if (!config.webhookSecret || !signature) return false
  try {
    const expected = crypto
      .createHmac("sha256", config.webhookSecret)
      .update(rawBody)
      .digest("hex")
    const a = Buffer.from(expected)
    const b = Buffer.from(signature)
    return a.length === b.length && crypto.timingSafeEqual(a, b)
  } catch {
    return false
  }
}
