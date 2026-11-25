// ---------------------------------------------------------------------------
// Transactional email — thin wrapper over the AWS SES v2 transport that the OTP
// flow already uses. Delivery failures never break the calling request: the
// caller falls back to surfacing the link/token to the admin (sandbox mode).
// ---------------------------------------------------------------------------
import { sendSESEmail } from "./otp/delivery"

export interface MailResult {
  ok: boolean
  skipped?: boolean
  error?: string
}

export function emailConfigured(): boolean {
  return Boolean(
    (process.env.OTP_AWS_SES_REGION || process.env.AWS_REGION) &&
      (process.env.OTP_AWS_ACCESS_KEY_ID || process.env.AWS_ACCESS_KEY_ID),
  )
}

export async function sendTransactionalEmail(params: {
  to: string
  subject: string
  text: string
  html?: string
}): Promise<MailResult> {
  if (!params.to || !emailConfigured()) return { ok: false, skipped: true, error: "Email delivery is not configured" }
  try {
    const result = await sendSESEmail({
      to: params.to,
      from: process.env.SUPPORT_EMAIL || "support@workzenhr.in",
      subject: params.subject,
      text: params.text,
      html: params.html || `<div style="font-family:Arial,sans-serif;font-size:14px;line-height:1.6"><p>${params.text
        .split("\n")
        .filter(Boolean)
        .join("</p><p>")}</p></div>`,
    })
    return result
  } catch (error) {
    console.error("[mail] delivery failed", (error as Error).message)
    return { ok: false, error: (error as Error).message }
  }
}

/** Absolute link to a tenant surface (falls back to the configured app URL). */
export function tenantUrl(slug: string, path = ""): string {
  const root = (process.env.NEXT_PUBLIC_APP_ROOT_DOMAIN || "workzenhr.in").replace(/^https?:\/\//, "").replace(/\/+$/, "")
  const protocol = root.startsWith("localhost") || root.startsWith("127.0.0.1") ? "http" : "https"
  return `${protocol}://${slug}.${root}${path}`
}

export function appUrl(path = ""): string {
  const root = (process.env.NEXT_PUBLIC_APP_ROOT_DOMAIN || "workzenhr.in").replace(/^https?:\/\//, "").replace(/\/+$/, "")
  const protocol = root.startsWith("localhost") || root.startsWith("127.0.0.1") ? "http" : "https"
  return `${protocol}://${root}${path}`
}
