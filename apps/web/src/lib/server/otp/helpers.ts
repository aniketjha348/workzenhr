// ---------------------------------------------------------------------------
// OTP helpers — single source of truth for key derivation, masking and
// channel detection. service.ts and the API barrel both re-export from here.
// ---------------------------------------------------------------------------

/** Canonical OTP store key: email lowercased, phone reduced to last 10 digits,
 *  scoped by workspace so an OTP can never be used against another tenant. */
export function getOtpStoreKey(identifier: string, workspace?: string | null): string {
  const raw = (identifier || "").trim()
  const normalized = raw.includes("@")
    ? raw.toLowerCase()
    : raw.replace(/\D/g, "").slice(-10)
  const scope = (workspace || "").trim().toLowerCase()
  return `${scope}:${normalized}`
}

/** OTPs are keyed by the resolved account, not by an alias supplied by the client. */
export function getOtpStoreKeyForUser(userType: "PLATFORM" | "TENANT", userId: string): string {
  return `otp:${userType}:${userId}`
}

/** Mask an email/phone for display: a***@example.com / +91 ******3210 */
export function maskIdentifier(identifier: string): string {
  const clean = (identifier || "").trim()
  if (clean.includes("@")) {
    const [local, domain] = clean.split("@")
    if (local.length <= 2) return `${local[0]}*@${domain}`
    return `${local[0]}${"*".repeat(Math.min(local.length - 2, 4))}${local[local.length - 1]}@${domain}`
  }
  const digits = clean.replace(/\D/g, "")
  if (digits.length >= 10) {
    const last4 = digits.slice(-4)
    const country = digits.length > 10 ? `+${digits.slice(0, digits.length - 10)} ` : "+91 "
    return `${country}******${last4}`
  }
  return clean
}

/** The identifier alone decides the delivery channel: email → email, phone → SMS.
 *  Users are never asked to pick a channel manually. */
export function detectOtpChannel(identifier: string): "email" | "sms" {
  return (identifier || "").includes("@") ? "email" : "sms"
}

export interface UserLookupResult {
  userType: "PLATFORM" | "TENANT"
  userId: string
  userEmail: string
  userName: string
  userRole: string
  tenantId?: string
  tenantSlug?: string
  tenantName?: string
  employeeId?: string | null
}
