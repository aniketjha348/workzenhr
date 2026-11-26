import { parseJsonStrict } from "@/lib/server/json"
import { NextResponse } from "next/server"
import { verifyWebhookSignature } from "@/lib/server/razorpay"
import { recallPaymentOrder } from "@/lib/server/payment-orders"
import { recordFailedPayment, settlePayment } from "@/lib/server/billing"

export async function POST(req: Request) {
  try {
    const signature = req.headers.get("x-razorpay-signature") || ""
    const rawBody = await req.text()
    if (!signature || !verifyWebhookSignature(rawBody, signature)) {
      return NextResponse.json({ error: "Invalid webhook signature" }, { status: 400 })
    }

    type WebhookEntity = {
      id?: string
      order_id?: string
      amount?: number
      amount_paid?: number
      currency?: string
      status?: string
      description?: string
      error_description?: string
      error_code?: string
      notes?: { tenantId?: string; subscriptionId?: string; planId?: string; billingCycle?: string }
    }
    type WebhookPayload = { event?: string; payload?: { payment?: { entity?: WebhookEntity }; order?: { entity?: WebhookEntity } } }
    const payload = parseJsonStrict<WebhookPayload>(rawBody, "webhook body")
    const event = payload.event as string
    const paymentEntity = payload.payload?.payment?.entity
    const orderEntity = payload.payload?.order?.entity
    if (!paymentEntity && !orderEntity) return NextResponse.json({ ok: true, message: "Ignored event" })

    const orderId = paymentEntity?.order_id || orderEntity?.id
    const pending = orderId ? await recallPaymentOrder(orderId) : null
    const tenantId = pending?.tenantId || paymentEntity?.notes?.tenantId || orderEntity?.notes?.tenantId
    // A payment that cannot be attributed to a workspace must never be settled.
    if (!tenantId) return NextResponse.json({ error: "Payment is not linked to a workspace" }, { status: 422 })
    const subscriptionId = pending?.subscriptionId || paymentEntity?.notes?.subscriptionId || orderEntity?.notes?.subscriptionId
    const planId = pending?.planId || paymentEntity?.notes?.planId || orderEntity?.notes?.planId
    const cycle = pending?.billingCycle || paymentEntity?.notes?.billingCycle || orderEntity?.notes?.billingCycle
    const billingCycle = cycle === "ANNUAL" ? "ANNUAL" : cycle === "MONTHLY" ? "MONTHLY" : undefined

    if (event === "payment.captured") {
      const reference = paymentEntity?.id
      const amountPaise = Number(paymentEntity?.amount)
      const amountPaidPaise = Number(paymentEntity?.amount_paid)
      const currency = paymentEntity?.currency
      if (!reference || !Number.isInteger(amountPaise) || amountPaise <= 0 || !Number.isInteger(amountPaidPaise)) {
        return NextResponse.json({ error: "Payment reference or amount invalid" }, { status: 400 })
      }
      if (!pending || !orderId) return NextResponse.json({ error: "Payment order is unknown or expired" }, { status: 422 })
      if (amountPaise !== pending.amount * 100 || amountPaidPaise !== pending.amount * 100 || currency !== "INR") {
        return NextResponse.json({ error: "Paid amount or currency does not match the order" }, { status: 400 })
      }
      if (paymentEntity?.status !== "captured") {
        return NextResponse.json({ error: "Payment is not captured" }, { status: 400 })
      }

      const payment = await settlePayment({
        tenantId,
        subscriptionId,
        planId,
        billingCycle,
        amount: amountPaise / 100,
        baseAmount: pending.baseAmount,
        taxJson: pending.taxJson,
        reference,
        provider: "RAZORPAY",
        description: paymentEntity?.description || `Razorpay settlement (${reference})`,
        orderId,
        actor: { email: "system@razorpay.webhook", role: "SYSTEM" },
      })
      return NextResponse.json({ ok: true, paymentId: payment.id, status: payment.status })
    }

    if (event === "payment.failed") {
      const reference = paymentEntity?.id
      const amount = Math.round(Number(paymentEntity?.amount || 0) / 100)
      if (!reference || !Number.isFinite(amount) || amount <= 0) return NextResponse.json({ ok: true, ignored: true })
      if (!tenantId) return NextResponse.json({ error: "Payment cannot be mapped to a tenant" }, { status: 422 })
      const payment = await recordFailedPayment({
        tenantId,
        amount,
        reference,
        provider: "RAZORPAY",
        description: `Razorpay failure (${reference})`,
        failureReason: paymentEntity?.error_description || "Payment failed via Razorpay",
        actor: { email: "system@razorpay.webhook", role: "SYSTEM" },
      })
      return NextResponse.json({ ok: true, paymentId: payment.id, status: payment.status })
    }

    return NextResponse.json({ ok: true, received: true, event })
  } catch (error) {
    console.error("[razorpay-webhook] Processing error:", error)
    return NextResponse.json({ error: "Webhook processing error" }, { status: 500 })
  }
}
