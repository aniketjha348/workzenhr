// ---------------------------------------------------------------------------
// OTP Authentication Engine (Email & Mobile SMS)
// Generates, stores (with 5-minute TTL), and verifies one-time passwords for
// multi-tenant HRMS users and platform administrators.
// ---------------------------------------------------------------------------
import { randomInt } from "crypto"
import { db } from "@/lib/db"
import { createSession, type AuthCtx } from "../auth"
import { auditPlatform, auditTenant, ApiError } from "../api"
import { ADMIN_HOST, tenantHost, type HostKind } from "@/lib/host"
import { APP_ENV } from "../env"
import { otpStore, type OtpRecord } from "./store"
import { sendOtpToChannel } from "./delivery"
import { findUserByIdentifier } from "./lookup"
import { getOtpStoreKey, maskIdentifier, detectOtpChannel } from "./helpers"
export { findUserByIdentifier }
export { getOtpStoreKey, maskIdentifier, detectOtpChannel }

export async function sendOtp(params: {
  identifier: string
  channel: "email" | "sms"
  workspace?: string
  host?: HostKind
}) {
  const user = await findUserByIdentifier(params.identifier, params.workspace, params.host)
  if (!user) {
    throw new ApiError(404, "No active account found for that email or mobile number.", "USER_NOT_FOUND")
  }

  // 6-digit cryptographic-safe random code using CSPRNG
  const code = randomInt(100000, 1000000).toString()
  const expiresInSeconds = 300 // 5 minutes
  const expiresAt = Date.now() + expiresInSeconds * 1000

  const scope = params.workspace || user.tenantSlug
  const key = getOtpStoreKey(params.identifier, scope)
  const aliasKey = user.userEmail ? getOtpStoreKey(user.userEmail, scope) : null
  const storeKeys = aliasKey && aliasKey !== key ? [key, aliasKey] : [key]

  const now = new Date()
  const isDev = process.env.OTP_DEMO_MODE === "true" || (process.env.NODE_ENV === "development" && APP_ENV !== "production")
  const record: OtpRecord = {
    key,
    code,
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
    storeKeys,
    attempts: 0,
    expiresAt: new Date(expiresAt),
    createdAt: now,
  }

  // Persist BEFORE sending so the code is shareable across tasks/restarts.
  for (const k of storeKeys) await otpStore.set(k, record)

  // Deliver for real. In local/dev-without-AWS sandboxes (OTP_DEMO_MODE) we
  // do not fail the request — the code is already stored and visible via the
  // response when the caller opts into dev debugging.
  const delivered = await sendOtpToChannel(params.channel, {
    to: params.identifier,
    from: params.identifier,
    subject: "WorkZenHR OTP",
    text: `Your WorkZenHR OTP is ${code}. It expires in 5 minutes.`,
    html: `<div style="font-family:Arial,sans-serif;font-size:20px"><p>Your WorkZenHR OTP is <b>${code}</b>.</p><p>It expires in 5 minutes.</p></div>`,
    message: `WorkZenHR OTP: ${code}. Valid for 5 minutes.`,
  })
  if (!delivered.ok && !isDev) {
    console.error(`[otp] delivery failed for ${maskIdentifier(params.identifier)}: ${delivered.error}`)
    throw new ApiError(503, "Failed to send OTP. Please try again.", "OTP_DELIVERY_FAILED")
  }

  const destination = maskIdentifier(params.identifier)

  return {
    ok: true,
    channel: params.channel,
    destination,
    expiresInSeconds,
    message: `6-digit OTP sent to ${destination} via ${params.channel.toUpperCase()}. Valid for 5 minutes.`,
    ...(isDev ? { simulatedOtp: code } : {}),
  }
}

/** Verify OTP code and produce authenticated session */
export async function verifyOtp(params: {
  identifier: string
  code: string
  workspace?: string
  host?: HostKind
  ip?: string
  userAgent?: string
}) {
  const key = getOtpStoreKey(params.identifier, params.workspace)
  let record = await otpStore.get(key)
  let matchedKey = key

  if (!record) {
    // Fallback: match by identifier across store entries. Workspace-bound OTPs
    // may only be verified on their own workspace; universal verification (no
    // workspace, e.g. root-domain login) may find a record stored under the
    // user's tenant scope. Track the key the record was found under so
    // consumption deletes the right entries.
    const norm = params.identifier.trim().toLowerCase().replace(/\s+/g, "")
    const normDigits = norm.replace(/\D/g, "").slice(-10)
    const ws = (params.workspace || "").trim().toLowerCase()
    for (const [k, rec] of await otpStore.entries()) {
      const idMatch =
        rec.normalizedIdentifier === norm ||
        rec.userEmail.toLowerCase() === norm ||
        (normDigits.length >= 10 && rec.identifier.replace(/\D/g, "").slice(-10) === normDigits)
      if (!idMatch) continue
      if (ws && ws !== "admin" && rec.tenantSlug && rec.tenantSlug !== ws) continue
      if (ws === "admin" && rec.userType !== "PLATFORM") continue
      record = rec
      matchedKey = k
      break
    }
  }

  const storeKeysOf = (rec: OtpRecord, key: string): string[] => {
    const keys = [key]
    const emailKey = rec.userEmail ? getOtpStoreKey(rec.userEmail, rec.tenantSlug || undefined) : null
    if (emailKey && !keys.includes(emailKey)) keys.push(emailKey)
    return keys
  }

  const consume = async (rec: OtpRecord, key: string) => {
    for (const k of storeKeysOf(rec, key)) await otpStore.deleteKey(k)
  }

  if (!record) {
    throw new ApiError(400, "Invalid or expired OTP. Please request a new code.", "OTP_NOT_FOUND")
  }

  if (Date.now() > record.expiresAt.getTime()) {
    await consume(record, matchedKey)
    throw new ApiError(400, "OTP has expired. Please request a new code.", "OTP_EXPIRED")
  }

  if (record.attempts >= 5) {
    await consume(record, matchedKey)
    throw new ApiError(429, "Too many invalid attempts. Please request a new OTP.", "OTP_MAX_ATTEMPTS")
  }

  if (record.code !== params.code.trim()) {
    for (const k of storeKeysOf(record, matchedKey)) {
      await otpStore.set(k, { ...record, key: k, attempts: record.attempts + 1 })
    }
    throw new ApiError(400, "Invalid OTP code. Please try again.", "OTP_MISMATCH")
  }

  // OTP verified! Consume every alias key so it can never be replayed.
  await consume(record, matchedKey)

  // Create session
  const session = await createSession(record.userType as "PLATFORM" | "TENANT", record.userId, params.ip, params.userAgent)

  // Update last login
  if (record.userType === "PLATFORM") {
    await db.platformUser.update({ where: { id: record.userId }, data: { lastLoginAt: new Date() } })
    await auditPlatform({ email: record.userEmail, role: record.userRole }, "platform.login.otp")
  } else if (record.tenantId) {
    await db.tenantUser.update({ where: { id: record.userId }, data: { lastLoginAt: new Date(), tempPassword: null } })
    await auditTenant(record.tenantId, { email: record.userEmail, role: record.userRole }, "auth.login.otp")
  }

  const redirect =
    record.userType === "PLATFORM"
      ? ADMIN_HOST
      : tenantHost(record.tenantSlug || "")

  const authCtx: AuthCtx =
    record.userType === "PLATFORM"
      ? {
          kind: "PLATFORM",
          user: {
            id: record.userId,
            email: record.userEmail,
            name: record.userName,
            role: record.userRole,
            status: "ACTIVE",
          },
        }
      : {
          kind: "TENANT",
          user: {
            id: record.userId,
            email: record.userEmail,
            name: record.userName,
            role: record.userRole,
            status: "ACTIVE",
            employeeId: record.employeeId || null,
          },
          tenant: {
            id: record.tenantId!,
            slug: record.tenantSlug!,
            name: record.tenantName || record.tenantSlug!,
            status: "ACTIVE",
            branding: {},
          },
        }

  return {
    ok: true,
    token: session.token,
    kind: record.userType,
    user: authCtx.user,
    tenant: record.userType === "TENANT" ? (authCtx as Extract<AuthCtx, { kind: "TENANT" }>).tenant : null,
    redirect,
  }
}
