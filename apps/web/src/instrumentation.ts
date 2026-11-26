export async function register() {
  if (process.env.NEXT_RUNTIME !== "nodejs" || process.env.NODE_ENV !== "production" || process.env.NEXT_PHASE === "phase-production-build") return
  const required = ["DATABASE_URL", "PLATFORM_DATABASE_URL", "SESSION_SECRET", "REDIS_URL"] as const
  const missing: string[] = required.filter((name) => !process.env[name])
  if (process.env.RAZORPAY_MOCK === "true") missing.push("RAZORPAY_MOCK=true is not allowed in production")
  if (process.env.OTP_DEMO_MODE === "true") missing.push("OTP_DEMO_MODE=true is not allowed in production")
  // The virtual-host header decides which workspace a request is treated as.
  // Trusting it in production lets a client pick a tenant host by header alone.
  if (process.env.ALLOW_VIRTUAL_HOST_HEADER === "true") missing.push("ALLOW_VIRTUAL_HOST_HEADER=true is not allowed in production")
  if (!process.env.S3_BUCKET_NAME && process.env.ALLOW_LOCAL_DOCUMENT_STORAGE !== "true") missing.push("S3_BUCKET_NAME")
  if (process.env.RAZORPAY_MOCK === "false") {
    for (const name of ["RAZORPAY_KEY_ID", "RAZORPAY_KEY_SECRET", "RAZORPAY_WEBHOOK_SECRET"] as const) {
      if (!process.env[name]) missing.push(name)
    }
  }
  if (process.env.OTP_DEMO_MODE !== "true" && !process.env.OTP_AWS_SES_REGION && !process.env.AWS_REGION) {
    missing.push("OTP_AWS_SES_REGION")
  }
  if (missing.length) throw new Error(`Missing required production configuration: ${missing.join(", ")}`)
}
