// ---------------------------------------------------------------------------
// Transactional email — SMTP when configured (SMTP_HOST), otherwise AWS SES v2
// (IAM role / OTP_AWS_* credentials). Delivery failures never break the calling
// request: the caller falls back to surfacing the link/token to the admin.
// ---------------------------------------------------------------------------
import nodemailer, { type Transporter } from "nodemailer"
import { sendSESEmail } from "./otp/delivery"

export interface MailResult {
  ok: boolean
  skipped?: boolean
  error?: string
}

export function smtpConfigured(): boolean {
  return Boolean(process.env.SMTP_HOST)
}

export function emailConfigured(): boolean {
  // SMTP explicitly wins; SES needs only a region because credentials may come
  // from the ECS task role rather than static env keys.
  return smtpConfigured() || Boolean(process.env.OTP_AWS_SES_REGION || process.env.AWS_REGION)
}

let smtpTransport: Transporter | null = null

function getSmtpTransport(): Transporter {
  if (!smtpTransport) {
    const port = Number.parseInt(process.env.SMTP_PORT || "", 10) || 587
    const user = process.env.SMTP_USER
    smtpTransport = nodemailer.createTransport({
      host: process.env.SMTP_HOST,
      port,
      secure: process.env.SMTP_SECURE === "true" || port === 465,
      ...(user ? { auth: { user, pass: process.env.SMTP_PASSWORD || "" } } : {}),
      connectionTimeout: 10_000,
      greetingTimeout: 10_000,
      socketTimeout: 20_000,
    })
  }
  return smtpTransport
}

const escapeHtml = (value: string) =>
  value.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;")

export async function sendTransactionalEmail(params: {
  to: string
  subject: string
  text: string
  html?: string
  /** SMTP only — the SES simple-send path cannot carry attachments. */
  attachments?: Array<{ filename: string; content: Buffer }>
}): Promise<MailResult> {
  if (!params.to) return { ok: false, skipped: true, error: "No recipient address" }
  if (!emailConfigured()) return { ok: false, skipped: true, error: "Email delivery is not configured" }
  if (params.attachments?.length && !smtpConfigured()) {
    return { ok: false, skipped: true, error: "Attachment delivery requires SMTP (SES simple send cannot carry attachments)" }
  }

  const html = params.html || `<div style="font-family:Arial,sans-serif;font-size:14px;line-height:1.6"><p>${params.text
    .split("\n")
    .filter(Boolean)
    .map(escapeHtml)
    .join("</p><p>")}</p></div>`

  if (smtpConfigured()) {
    try {
      const info = await getSmtpTransport().sendMail({
        from: process.env.SMTP_FROM || process.env.SUPPORT_EMAIL || "support@workzenhr.in",
        to: params.to,
        replyTo: process.env.SUPPORT_EMAIL || "support@workzenhr.in",
        subject: params.subject,
        text: params.text,
        html,
      })
      const rejected = info.rejected ?? []
      if (rejected.length > 0) return { ok: false, error: `SMTP rejected: ${rejected.join(", ")}` }
      return { ok: true }
    } catch (error) {
      // A broken pooled connection must not poison every later send.
      smtpTransport = null
      console.error("[mail] SMTP delivery failed", (error as Error).message)
      return { ok: false, error: (error as Error).message }
    }
  }

  try {
    return await sendSESEmail({
      to: params.to,
      from: process.env.SUPPORT_EMAIL || "support@workzenhr.in",
      subject: params.subject,
      text: params.text,
      html,
      ...(params.attachments?.length ? { attachments: params.attachments } : {}),
    })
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
