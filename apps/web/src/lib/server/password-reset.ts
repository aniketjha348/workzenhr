// ---------------------------------------------------------------------------
// Password-reset tokens: ONE token family for every flow.
//
// /auth/forgot-password issues a token here, and so do the admin "reset password"
// actions (tenant team + platform tenant actions). Before this module existed the
// admin flows used createInvitation() (base64url, stored on the user row) while
// /auth/reset-password only accepted a 64-hex token from password_reset_tokens —
// so every admin-generated reset link failed with INVALID_RESET_TOKEN and the
// target stayed locked out.
// ---------------------------------------------------------------------------
import { createHash, randomBytes } from "node:crypto"
import { platformDb } from "@/lib/db"
import { sendTransactionalEmail, emailConfigured } from "@/lib/server/mailer"

export const RESET_TOKEN_TTL_MINUTES = 60

export function hashResetToken(raw: string): string {
  return createHash("sha256").update(raw).digest("hex")
}

/** Tokens are 64 lowercase hex: the format /auth/reset-password validates. */
export function generateResetToken(): string {
  return randomBytes(32).toString("hex")
}

export interface IssueResetTokenInput {
  kind: "TENANT" | "PLATFORM"
  tenantUserId?: string | null
  platformUserId?: string | null
  email: string
  name: string
  /** Link prefix; the raw token is appended. */
  link: string
  /** Subject line, so an admin-initiated reset can read differently. */
  subject?: string
}

export interface IssuedResetToken {
  token: string
  expiresAt: Date
  delivered: boolean
}

/**
 * Issues and emails a reset token. The raw token is returned so the caller can
 * hand it over ONLY when delivery failed — never in a normal success response.
 */
export async function issuePasswordResetToken(input: IssueResetTokenInput): Promise<IssuedResetToken> {
  const token = generateResetToken()
  const expiresAt = new Date(Date.now() + RESET_TOKEN_TTL_MINUTES * 60_000)

  await platformDb.passwordResetToken.create({
    data: {
      tokenHash: hashResetToken(token),
      kind: input.kind,
      tenantUserId: input.tenantUserId || null,
      platformUserId: input.platformUserId || null,
      expiresAt,
    },
  })

  // Housekeeping: drop this account's stale tokens so a leaked old link dies.
  await platformDb.passwordResetToken.deleteMany({
    where: {
      ...(input.kind === "TENANT" ? { tenantUserId: input.tenantUserId } : { platformUserId: input.platformUserId }),
      OR: [{ usedAt: { not: null } }, { expiresAt: { lt: new Date() } }],
    },
  })

  const link = `${input.link}${token}`
  const text = `Hi ${input.name || "there"},\n\nReset your WorkZenHR password: ${link}\n\nThis link expires in ${RESET_TOKEN_TTL_MINUTES} minutes and can be used once. If you did not request this, you can safely ignore this email — your password will not change.`
  const result = await sendTransactionalEmail({
    to: input.email,
    subject: input.subject || "Reset your WorkZenHR password",
    text,
    html: `<div style="font-family:Arial,sans-serif;font-size:14px;line-height:1.6;color:#111827">
      <p>Hi ${input.name || "there"},</p>
      <p><a href="${link}" style="display:inline-block;background:#0f766e;color:#fff;padding:10px 18px;border-radius:6px;text-decoration:none">Reset your password</a></p>
      <p style="word-break:break-all;color:#0f766e">${link}</p>
      <p style="color:#6b7280">This link expires in ${RESET_TOKEN_TTL_MINUTES} minutes and can be used once.</p>
    </div>`,
  })
  if (!result.ok) {
    console.warn(
      `[auth] password reset email not delivered to ${input.email}: ${result.error}${emailConfigured() ? "" : " (email transport not configured)"}`,
    )
  }
  return { token, expiresAt, delivered: result.ok }
}
