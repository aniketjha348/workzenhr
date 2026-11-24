import { NextResponse } from "next/server"
import { platformDb as db } from "@/lib/db"
import { auditPlatform } from "@/lib/server/api"
import { verifyWebhookSignature } from "@/lib/server/razorpay"
import type { Tenant } from "@prisma/client"

export async function POST(req: Request) {
  try {
    const signature = req.headers.get("x-razorpay-signature") || ""
    const rawBody = await req.text()

    if (!signature || !verifyWebhookSignature(rawBody, signature)) {
      console.warn("[razorpay-webhook] Invalid or missing signature")
      return NextResponse.json({ error: "Invalid webhook signature" }, { status: 400 })
    }

    const payload = JSON.parse(rawBody)
    const event = payload.event as string
    const paymentEntity = payload.payload?.payment?.entity

    if (!paymentEntity && !payload.payload?.order) {
      return NextResponse.json({ ok: true, message: "Ignored event (no payment/order entity)" })
    }

    const tenantId = paymentEntity?.notes?.tenantId
    const subscriptionId = paymentEntity?.notes?.subscriptionId

    // 1. Handle payment captured / successful settlement
    if (event === "payment.captured" || event === "order.paid") {
      const paymentRef = paymentEntity?.id || payload.payload?.order?.entity?.id || `razorpay_${Date.now()}`
      const amountPaise = paymentEntity?.amount || payload.payload?.order?.entity?.amount || 0
      const amountInr = Math.round(amountPaise / 100)
      if (!amountPaise || amountInr <= 0) {
        console.warn("[razorpay-webhook] payment.captured with zero/invalid amount", { reference: paymentRef })
        return NextResponse.json({ error: "Payment amount invalid" }, { status: 400 })
      }

      // idempotency: never double-record a captured payment
      const existingCapture = await db.payment.findFirst({ where: { reference: paymentRef } })
      if (existingCapture) {
        return NextResponse.json({ ok: true, message: "Payment already recorded", paymentId: existingCapture.id })
      }

      // Look up tenant
      let tenant: Tenant | null = null
      if (tenantId) {
        tenant = await db.tenant.findUnique({ where: { id: tenantId } })
      }
      if (!tenant && paymentEntity?.notes?.tenantSlug) {
        tenant = await db.tenant.findUnique({ where: { slug: paymentEntity.notes.tenantSlug } })
      }

      // Check idempotency: avoid duplicate payment records
      const existing = await db.payment.findFirst({ where: { reference: paymentRef } })
      if (existing) {
        return NextResponse.json({ ok: true, message: "Payment already recorded", paymentId: existing.id })
      }

      if (tenant) {
        const seq = (await db.payment.count()) + 1
        const invoiceNumber = `INV-${new Date().getFullYear()}-${String(seq).padStart(4, "0")}`

        const payment = await db.payment.create({
          data: {
            tenantId: tenant.id,
            subscriptionId: subscriptionId || (await db.subscription.findUnique({ where: { tenantId: tenant.id } }))?.id,
            invoiceNumber,
            amount: amountInr || 1,
            currency: paymentEntity?.currency || "INR",
            status: "PAID",
            provider: "RAZORPAY",
            reference: paymentRef,
            description: paymentEntity?.description || `Razorpay settlement (${paymentRef})`,
            paidAt: new Date(),
          },
        })

        // Settle subscription if past due or trialing
        const sub = await db.subscription.findUnique({ where: { tenantId: tenant.id } })
        if (sub && (sub.status === "PAST_DUE" || sub.status === "TRIALING")) {
          const renewsAt = new Date()
          renewsAt.setMonth(renewsAt.getMonth() + (sub.billingCycle === "ANNUAL" ? 12 : 1))
          await db.subscription.update({
            where: { id: sub.id },
            data: { status: "ACTIVE", renewsAt, trialEndsAt: null },
          })
          if (tenant.status === "TRIALING") {
            await db.tenant.update({ where: { id: tenant.id }, data: { status: "ACTIVE" } })
          }
        }

        await auditPlatform(
          { email: "system@razorpay.webhook", role: "SYSTEM" },
          "payment.webhook_captured",
          {
            entityType: "Payment",
            entityId: payment.id,
            tenantSlug: tenant.slug,
            meta: { invoiceNumber, amount: amountInr, reference: paymentRef, event },
          }
        )

        return NextResponse.json({ ok: true, paymentId: payment.id, status: "PAID" }, { status: 200 })
      }
    }

    // 2. Handle payment failed
    if (event === "payment.failed") {
      const paymentRef = paymentEntity?.id || `fail_${Date.now()}`
      const amountPaise = paymentEntity?.amount || 0
      const amountInr = Math.round(amountPaise / 100)
      const failureReason = paymentEntity?.error_description || "Payment failed via Razorpay"

      // idempotency: duplicate failed webhooks must not create duplicate rows
      const existingFailure = await db.payment.findFirst({ where: { reference: paymentRef } })
      if (existingFailure) {
        return NextResponse.json({ ok: true, message: "Payment failure already recorded", paymentId: existingFailure.id })
      }

      let tenant: Tenant | null = null
      if (tenantId) {
        tenant = await db.tenant.findUnique({ where: { id: tenantId } })
      }

      if (tenant) {
        const seq = (await db.payment.count()) + 1
        const invoiceNumber = `INV-${new Date().getFullYear()}-${String(seq).padStart(4, "0")}`

        const payment = await db.payment.create({
          data: {
            tenantId: tenant.id,
            subscriptionId: subscriptionId || (await db.subscription.findUnique({ where: { tenantId: tenant.id } }))?.id,
            invoiceNumber,
            amount: amountInr,
            currency: paymentEntity?.currency || "INR",
            status: "FAILED",
            provider: "RAZORPAY",
            reference: paymentRef,
            description: `Payment failure (${paymentRef})`,
            failureReason: failureReason.slice(0, 500),
            paidAt: null,
          },
        })

        await auditPlatform(
          { email: "system@razorpay.webhook", role: "SYSTEM" },
          "payment.webhook_failed",
          {
            entityType: "Payment",
            entityId: payment.id,
            tenantSlug: tenant.slug,
            meta: { invoiceNumber, amount: amountInr, failureReason, event },
          }
        )

        return NextResponse.json({ ok: true, paymentId: payment.id, status: "FAILED" }, { status: 200 })
      }
    }

    return NextResponse.json({ ok: true, received: true, event })
  } catch (err) {
    console.error("[razorpay-webhook] Processing error:", err)
    return NextResponse.json({ error: "Webhook processing error" }, { status: 500 })
  }
}
