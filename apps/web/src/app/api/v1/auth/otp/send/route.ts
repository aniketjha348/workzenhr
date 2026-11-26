import { z } from "zod"
import { NextResponse } from "next/server"
import { route, parseBody, clientIp, fail } from "@/lib/server/api"
import { resolveVirtualHost } from "@/lib/server/auth"
import { sendOtp, detectOtpChannel } from "@/lib/server/otp"
import { checkRateLimit } from "@/lib/server/rate-limit"

const schema = z.object({
  identifier: z.string().min(3, "Enter your email or 10-digit mobile number"),
  // Channel is optional and only ever a fallback: the identifier decides where
  // the OTP goes (email → email, phone → SMS). Never ask the user to pick.
  channel: z.enum(["email", "sms"]).optional(),
  workspace: z.string().optional(),
})

export const POST = route(async (req) => {
  const body = await parseBody(req, schema)
  const host = resolveVirtualHost(req)
  const ip = clientIp(req)

  // 1. IP-level rate limit: max 10 requests per 5 minutes
  const ipLimit = await checkRateLimit(`otp:ip:${ip}`, 10, 300)
  if (!ipLimit.success) {
    return fail(
      429,
      `Too many OTP requests from your IP. Please wait ${ipLimit.resetInSeconds}s before retrying.`,
      "RATE_LIMITED"
    )
  }

  // 2. Identifier-level rate limit: max 3 OTP requests per phone/email per 5 minutes
  const idKey = body.identifier.trim().toLowerCase()
  const idLimit = await checkRateLimit(`otp:id:${idKey}`, 3, 300)
  if (!idLimit.success) {
    return fail(
      429,
      `Too many OTP requests for this number/email. Please wait ${idLimit.resetInSeconds}s before retrying.`,
      "RATE_LIMITED"
    )
  }

  // No workspace host and no workspace slug: we cannot tell which tenant the
  // account belongs to, and we must not scan every tenant to guess.
  if (host.kind !== "tenant" && host.kind !== "admin" && !body.workspace?.trim()) {
    return fail(400, "Enter your workspace to sign in with an OTP (e.g. acme).", "WORKSPACE_REQUIRED")
  }

  const result = await sendOtp({
    identifier: body.identifier,
    channel: detectOtpChannel(body.identifier),
    workspace: body.workspace,
    host,
  })

  return NextResponse.json(result)
})
