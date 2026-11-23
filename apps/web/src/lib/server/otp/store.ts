// ---------------------------------------------------------------------------
// OTP Authentication Engine (Email & Mobile SMS)
// Generates, stores (with 5-minute TTL), and verifies one-time passwords for
// multi-tenant HRMS users and platform administrators.
// ---------------------------------------------------------------------------
import type { HostKind } from "@/lib/host"
export interface OtpRecord {
  identifier: string
  normalizedIdentifier: string
  code: string
  channel: "email" | "sms"
  expiresAt: number
  attempts: number
  userType: "PLATFORM" | "TENANT"
  userId: string
  userEmail: string
  userName: string
  userRole: string
  tenantId?: string
  tenantSlug?: string
  tenantName?: string
  employeeId?: string | null
  /** Every store key this record is registered under (identifier alias + email). */
  storeKeys?: string[]
}

// In-memory OTP storage with TTL.
// (In production with multi-instance containers, backed by Redis)
const otpStore = new Map<string, OtpRecord>()

// Clean up expired entries every 60 seconds
setInterval(() => {
  const now = Date.now()
  for (const [key, rec] of otpStore.entries()) {
    if (rec.expiresAt < now) {
      otpStore.delete(key)
    }
  }
}, 60000).unref?.()

export { otpStore }
