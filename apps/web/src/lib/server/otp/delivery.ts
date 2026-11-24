// ---------------------------------------------------------------------------
// OTP delivery — real-world transports.
//
// The OTP store is stateless/DB-backed so it works across every ECS task.
// Delivery is AWS-only and env-driven:
//
//   Email (SES v2 REST, signed with SigV4):        OTP_SES_FROM (default noreply@workzenhr.in), OTP_AWS_SES_REGION
//   SMS   (EndUserMessagingPhone v2, signed):      OTP_PHONE_REGION, OTP_PHONE_NUMBER_TO_POOL, OTP_PHONE_SENDER_ID
//   Shared AWS creds:                              AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY
//
// Local/dev without creds falls back to OTP_DEMO_MODE=true (store.ts only).
// ---------------------------------------------------------------------------
import crypto from "crypto"
import { defaultProvider } from "@aws-sdk/credential-provider-node"

export interface EmailParams {
  to: string
  from: string
  subject: string
  text: string
  html: string
}

export interface SmsParams {
  to: string
  message: string
}

export interface DeliveryResult {
  ok: boolean
  error?: string
}

interface AwsCreds {
  accessKeyId: string
  secretAccessKey: string
  sessionToken?: string
  region: string
}

async function getAwsCreds(): Promise<AwsCreds | null> {
  const region = process.env.OTP_AWS_SES_REGION || process.env.OTP_AWS_PHONE_REGION || process.env.AWS_REGION || ""
  if (!region) return null
  const accessKeyId = process.env.OTP_AWS_ACCESS_KEY_ID || process.env.AWS_ACCESS_KEY_ID || ""
  const secretAccessKey = process.env.OTP_AWS_SECRET_ACCESS_KEY || process.env.AWS_SECRET_ACCESS_KEY || ""
  if (accessKeyId && secretAccessKey) return { accessKeyId, secretAccessKey, region }
  const credentials = await defaultProvider()()
  if (!credentials.accessKeyId || !credentials.secretAccessKey) return null
  return { accessKeyId: credentials.accessKeyId, secretAccessKey: credentials.secretAccessKey, sessionToken: credentials.sessionToken, region }
}

// ---------------------------------------------------------------------------
// SigV4 signing (hand-rolled with node:crypto; ~30 lines, no SDK dependency)
// ---------------------------------------------------------------------------
const HEX_SHA256 = (data: string | Buffer): string => crypto.createHash("sha256").update(data).digest("hex")
const HMAC = (key: Buffer, msg: string): Buffer => crypto.createHmac("sha256", key).update(msg).digest()
const URI_ENCODE = (v: string) => encodeURIComponent(v).replace(/[!'()*]/g, (c) => `%${c.charCodeAt(0).toString(16).toUpperCase()}`)

function signRequest(
  creds: AwsCreds,
  method: string,
  host: string,
  region: string,
  service: string,
  path: string,
  payload: string,
  amzDate: string,
  dateStamp: string,
): { headers: Record<string, string>; payloadHash: string } {
  const payloadHash = HASH256_NON_EMPTY(payload)
  const headers: Record<string, string> = {
    host,
    "x-amz-date": amzDate,
    "x-amz-content-sha256": payloadHash,
    "content-type": "application/json",
    ...(creds.sessionToken ? { "x-amz-security-token": creds.sessionToken } : {}),
  }
  const signedHeaders = Object.keys(headers).sort().map((h) => `${h}:${headers[h]}\n`).join("")
  const signedHeadersList = Object.keys(headers).sort().join(";")
  const canonicalRequest = `${method}\n${path}\n\n${signedHeaders}\n${signedHeadersList}\n${payloadHash}`
  const stringToSign = `AWS4-HMAC-SHA256\n${amzDate}\n${service}/${region}\n${HASH256_NON_EMPTY(canonicalRequest)}`
  const kDate = HMAC(Buffer.from(`AWS4${creds.secretAccessKey}`, "utf8"), dateStamp)
  const kRegion = HMAC(kDate, region)
  const kService = HMAC(kRegion, service)
  const kSigning = HMAC(kService, "aws4_request")
  const signature = crypto.createHmac("sha256", kSigning).update(stringToSign).digest("hex")
  return {
    headers: {
      ...headers,
      authorization: `AWS4-HMAC-SHA256 Credential=${creds.accessKeyId}/${dateStamp}/${region}/${service}/aws4_request, SignedHeaders=${signedHeadersList}, Signature=${signature}`,
    },
    payloadHash,
  }
}

function HASH256_NON_EMPTY(data: string): string {
  // canonical hash for empty-string hashing is still fine; encode body always
  return crypto.createHash("sha256").update(data).digest("hex")
}

async function awsRest({
  creds,
  method,
  host,
  region,
  service,
  path,
  body,
}: {
  creds: AwsCreds
  method: "GET" | "POST" | "PUT" | "DELETE"
  host: string
  region: string
  service: string
  path: string
  body: string
}): Promise<{ status: number; text: string }> {
  const now = new Date()
  const amzDate = now.toISOString().replace(/[:-]/g, "").replace(/\.\d{3}Z/, "Z")
  const dateStamp = now.toISOString().slice(0, 10)
  const { headers } = signRequest(creds, method, host, region, service, path, body, amzDate, dateStamp)
  const response = await fetch(`https://${host}${path}`, {
    method,
    headers,
    body,
    signal: AbortSignal.timeout(10_000),
  })
  return { status: response.status, text: await response.text().catch(() => "") }
}

// ---------------------------------------------------------------------------
// Email — AWS SES v2 POST /v2/email/outbound-emails
// ---------------------------------------------------------------------------
export async function sendSESEmail(params: EmailParams): Promise<DeliveryResult> {
  const creds = await getAwsCreds()
  if (!creds) return { ok: false, error: "OTP delivery via AWS SES is not configured (set OTP_AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY / OTP_AWS_SES_REGION)" }
  const from = process.env.OTP_SES_FROM || "noreply@workzenhr.in"
  const body = JSON.stringify({
    FromEmailAddress: from,
    Destination: { ToAddresses: [params.to] },
    Content: { Simple: { Subject: { Data: params.subject }, Body: { Text: { Data: params.text }, Html: { Data: params.html } } } },
    ReplyToAddress: params.from,
  })
  const host = `email.${creds.region}.amazonaws.com`
  const res = await awsRest({ creds, method: "POST", host, region: creds.region, service: "sesv2", path: "/v2/email/outbound-emails", body })
  if (res.status >= 200 && res.status < 300) return { ok: true }
  return { ok: false, error: `SES returned ${res.status}: ${res.text.slice(0, 200)}` }
}

// ---------------------------------------------------------------------------
// SMS — AWS EndUserMessagingPhone v2 POST /v2/phone/outbound-sms
// ---------------------------------------------------------------------------
export async function sendEndUserMessagingSMS(params: SmsParams): Promise<DeliveryResult> {
  const creds = await getAwsCreds()
  const poolId = process.env.OTP_PHONE_NUMBER_TO_POOL
  const senderId = process.env.OTP_PHONE_SENDER_ID || "WorkZenHR"
  if (!creds || !poolId) {
    return { ok: false, error: "OTP delivery via AWS End User Messaging is not configured (set OTP_AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY / OTP_PHONE_REGION / OTP_PHONE_NUMBER_TO_POOL)" }
  }
  const body = JSON.stringify({
    NumberToSendTo: params.to,
    MessageBody: params.message,
    MessageType: "TRANSACTIONAL",
    OriginationIdentificationId: senderId,
    NumberPoolId: poolId,
  })
  const host = `sms.${creds.region}.amazonaws.com`
  const res = await awsRest({ creds, method: "POST", host, region: creds.region, service: "sms", path: "/v2/phone/outbound-sms", body })
  if (res.status >= 200 && res.status < 300) return { ok: true }
  return { ok: false, error: `End User Messaging returned ${res.status}: ${res.text.slice(0, 200)}` }
}

/** One channel by identifier type: emails via SES, phones via EndUserMessagingPhone. */
export async function sendOtpToChannel(
  channel: "email" | "sms",
  params: EmailParams | SmsParams,
): Promise<DeliveryResult> {
  if (channel === "email") {
    return sendSESEmail(params as EmailParams)
  }
  return sendEndUserMessagingSMS(params as SmsParams)
}
