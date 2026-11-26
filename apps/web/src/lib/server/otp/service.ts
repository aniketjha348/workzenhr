// OTP authentication with hashed, single-use codes and fresh account checks.
import { randomInt } from "node:crypto"
import { db, platformDb } from "@/lib/db"
import { createSession, type AuthCtx } from "../auth"
import { auditPlatform, ApiError } from "../api"
import { ADMIN_HOST, tenantHost, type HostKind } from "@/lib/host"
import { otpStore, type OtpRecord } from "./store"
import { sendOtpToChannel } from "./delivery"
import { findUserByIdentifier } from "./lookup"
import { detectOtpChannel, getOtpStoreKeyForUser, maskIdentifier } from "./helpers"
import { hashOtp, safeEqualHex } from "../tokens"

export { findUserByIdentifier }
export { getOtpStoreKey, getOtpStoreKeyForUser, maskIdentifier, detectOtpChannel } from "./helpers"

export async function sendOtp(params: {
  identifier: string
  channel: "email" | "sms"
  workspace?: string
  host?: HostKind
}) {
  const user = await findUserByIdentifier(params.identifier, params.workspace, params.host)
  const destination = maskIdentifier(params.identifier)
  const genericResponse = {
    ok: true as const,
    channel: params.channel,
    destination,
    expiresInSeconds: 300,
    message: `If an active account exists, a 6-digit OTP was sent to ${destination} via ${params.channel.toUpperCase()}.`,
  }
  if (!user) return genericResponse

  const code = randomInt(100000, 1000000).toString()
  const key = getOtpStoreKeyForUser(user.userType, user.userId)
  const record: OtpRecord = {
    key,
    codeHash: hashOtp(code),
    identifier: params.identifier,
    normalizedIdentifier: params.identifier.trim().toLowerCase(),
    userType: user.userType,
    userId: user.userId,
    userEmail: user.userEmail,
    userName: user.userName,
    userRole: user.userRole,
    tenantId: user.tenantId ?? null,
    tenantSlug: user.tenantSlug ?? null,
    tenantName: user.tenantName ?? null,
    employeeId: user.employeeId ?? null,
    attempts: 0,
    expiresAt: new Date(Date.now() + 300_000),
    createdAt: new Date(),
  }
  await otpStore.set(key, record)

  // Demo OTP exposure is never allowed in a production runtime, even when a
  // stale deployment variable still asks for it. Fail closed instead of
  // handing a valid login code to an unauthenticated caller.
  // Explicit opt-in only. The old fallback treated any non-production APP_ENV as
  // demo mode, so a staging/preview deployment returned live login codes to an
  // unauthenticated caller. NODE_ENV is checked as well so a production build
  // never exposes them even if OTP_DEMO_MODE leaks into the environment.
  const isDev = process.env.NODE_ENV !== "production" && process.env.OTP_DEMO_MODE === "true"
  const delivered = await sendOtpToChannel(params.channel, {
    to: params.identifier,
    from: params.identifier,
    subject: "WorkZenHR OTP",
    text: `Your WorkZenHR OTP is ${code}. It expires in 5 minutes.`,
    html: `<div style="font-family:Arial,sans-serif;font-size:20px"><p>Your WorkZenHR OTP is <b>${code}</b>.</p><p>It expires in 5 minutes.</p></div>`,
    message: `WorkZenHR OTP: ${code}. Valid for 5 minutes.`,
  })
  if (!delivered.ok && !isDev) {
    await otpStore.deleteKey(key)
    console.error(`[otp] delivery failed for ${destination}: ${delivered.error}`)
    throw new ApiError(503, "Failed to send OTP. Please try again.", "OTP_DELIVERY_FAILED")
  }

  return { ...genericResponse, ...(isDev ? { simulatedOtp: code } : {}) }
}

export async function verifyOtp(params: {
  identifier: string
  code: string
  workspace?: string
  host?: HostKind
  ip?: string
  userAgent?: string
}) {
  const user = await findUserByIdentifier(params.identifier, params.workspace, params.host)
  if (!user) throw new ApiError(400, "Invalid or expired OTP.", "OTP_INVALID")

  const key = getOtpStoreKeyForUser(user.userType, user.userId)
  const record = await otpStore.get(key)
  if (!record || record.userId !== user.userId || record.userType !== user.userType) {
    throw new ApiError(400, "Invalid or expired OTP.", "OTP_INVALID")
  }

  const suppliedHash = hashOtp(params.code)
  if (!safeEqualHex(suppliedHash, record.codeHash)) {
    const attempt = await otpStore.incrementAttempts(key)
    if (attempt === "LOCKED") {
      await otpStore.deleteKey(key)
      throw new ApiError(429, "Too many invalid attempts. Please request a new OTP.", "OTP_MAX_ATTEMPTS")
    }
    throw new ApiError(400, "Invalid or expired OTP.", "OTP_INVALID")
  }

  if (!await otpStore.consume(key, suppliedHash)) {
    throw new ApiError(400, "Invalid or expired OTP.", "OTP_INVALID")
  }

  let authCtx: AuthCtx
  if (user.userType === "PLATFORM") {
    const current = await platformDb.platformUser.findUnique({ where: { id: user.userId } })
    if (!current || current.status !== "ACTIVE") throw new ApiError(401, "Account unavailable.", "ACCOUNT_UNAVAILABLE")
    authCtx = {
      kind: "PLATFORM",
      user: { id: current.id, email: current.email, name: current.name, role: current.role, status: current.status },
    }
  } else {
    const current = await platformDb.tenantUser.findUnique({ where: { id: user.userId }, include: { tenant: true } })
    if (!current || current.status !== "ACTIVE" || current.mustChangePassword || !current.tenant || current.tenant.status === "SUSPENDED" || current.tenant.status === "DELETED") {
      throw new ApiError(401, "Account unavailable.", "ACCOUNT_UNAVAILABLE")
    }
    authCtx = {
      kind: "TENANT",
      user: { id: current.id, email: current.email, name: current.name, role: current.role, status: current.status, employeeId: current.employeeId },
      tenant: { id: current.tenant.id, slug: current.tenant.slug, name: current.tenant.name, status: current.tenant.status, branding: {} },
    }
  }

  const session = await createSession(authCtx.kind, authCtx.user.id, params.ip, params.userAgent)
  if (authCtx.kind === "PLATFORM") {
    await platformDb.platformUser.update({ where: { id: authCtx.user.id }, data: { lastLoginAt: new Date() } })
    await auditPlatform({ email: authCtx.user.email, role: authCtx.user.role }, "platform.login.otp")
  } else {
    await platformDb.tenantUser.update({ where: { id: authCtx.user.id }, data: { lastLoginAt: new Date() } })
    await platformDb.tenantAuditLog.create({ data: { tenantId: authCtx.tenant.id, actorEmail: authCtx.user.email, actorRole: authCtx.user.role, action: "auth.login.otp", entityType: "TenantUser", entityId: authCtx.user.id } })
  }

  return {
    ok: true as const,
    token: session.token,
    kind: authCtx.kind,
    user: authCtx.user,
    tenant: authCtx.kind === "TENANT" ? authCtx.tenant : null,
    redirect: authCtx.kind === "PLATFORM" ? ADMIN_HOST : tenantHost(authCtx.tenant.slug),
  }
}
