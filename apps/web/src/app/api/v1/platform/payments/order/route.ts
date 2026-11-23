import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody } from "@/lib/server/api"
import { createRazorpayOrder, getRazorpayConfig } from "@/lib/server/razorpay"

const orderSchema = z.object({
  tenantId: z.string().min(1),
  amount: z.number().int().min(1), // in INR
  currency: z.string().default("INR"),
  receipt: z.string().optional(),
  description: z.string().optional(),
})

export const POST = route(async (req) => {
  await requirePlatform(req, ["SUPER_ADMIN", "FINANCE"])
  const body = await parseBody(req, orderSchema)

  const tenant = await db.tenant.findUnique({
    where: { id: body.tenantId },
    include: { subscription: { include: { plan: true } } },
  })
  if (!tenant) throw new ApiError(404, "Tenant not found")

  const config = getRazorpayConfig()
  const order = await createRazorpayOrder({
    amount: body.amount,
    currency: body.currency,
    receipt: body.receipt || `rcpt_${tenant.slug}_${Date.now()}`,
    notes: {
      tenantId: tenant.id,
      tenantSlug: tenant.slug,
      subscriptionId: tenant.subscription?.id || "",
      description: body.description || `Payment for ${tenant.name}`,
    },
  })

  return ok(
    {
      ok: true,
      orderId: order.id,
      amount: order.amount,
      currency: order.currency,
      keyId: config.keyId,
      receipt: order.receipt,
      tenant: { id: tenant.id, name: tenant.name, slug: tenant.slug },
    },
    201
  )
})
