import { z } from "zod"
import { route, ok, fail, parseBody, auditPlatform, clientIp } from "@/lib/server/api"
import { checkRateLimit } from "@/lib/server/rate-limit"

const schema = z.object({
  name: z.string().min(2, "Name is required").max(80),
  email: z.string().email("Valid work email is required"),
  phone: z.string().min(8, "Valid phone number is required").max(20),
  orgName: z.string().min(2, "Company name is required").max(80),
  teamSize: z.string().optional(),
  slot: z.string().optional(),
})

export const POST = route(async (req) => {
  const ip = clientIp(req)
  const ipLimit = await checkRateLimit(`demo:ip:${ip}`, 5, 1800)
  if (!ipLimit.success) {
    return fail(
      429,
      `Too many demo requests submitted from this IP. Please wait ${Math.ceil(ipLimit.resetInSeconds / 60)} minutes.`,
      "RATE_LIMITED"
    )
  }

  const body = await parseBody(req, schema)

  // Record the demo booking request in platform audit trail for sales outreach
  await auditPlatform(
    { email: body.email, role: "DEMO_LEAD" },
    "lead.demo_requested",
    {
      entityType: "Lead",
      meta: {
        leadName: body.name,
        email: body.email,
        phone: body.phone,
        orgName: body.orgName,
        teamSize: body.teamSize || "16-50 employees",
        preferredSlot: body.slot || "Tomorrow 11:00 AM",
        requestedAt: new Date().toISOString(),
      },
    }
  )

  return ok({
    ok: true,
    message: "Live demo requested successfully. Our product specialist will connect on WhatsApp and email shortly.",
  })
})
