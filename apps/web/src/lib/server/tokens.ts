import { createHash, randomBytes, timingSafeEqual } from "node:crypto"

export function generateOpaqueToken(bytes = 32): string {
  return randomBytes(bytes).toString("base64url")
}

export function hashToken(token: string): string {
  return createHash("sha256").update(token).digest("hex")
}

export function hashOtp(code: string): string {
  return createHash("sha256").update(code.trim()).digest("hex")
}

export function safeEqualHex(a: string, b: string): boolean {
  const left = Buffer.from(a, "hex")
  const right = Buffer.from(b, "hex")
  return left.length === right.length && timingSafeEqual(left, right)
}

export function createInvitation() {
  const token = generateOpaqueToken()
  return {
    token,
    tokenHash: hashToken(token),
    expiresAt: new Date(Date.now() + 24 * 60 * 60 * 1000),
  }
}
