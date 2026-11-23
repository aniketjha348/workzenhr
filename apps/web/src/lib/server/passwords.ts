// Password hashing with node:crypto scrypt (no external dependency).
// Format: scrypt$N$r$p$saltHex$hashHex
import { randomBytes, scryptSync, timingSafeEqual } from "crypto"

const N = 16384, R = 8, P = 1, KEYLEN = 64

export function hashPassword(password: string): string {
  const salt = randomBytes(16)
  const hash = scryptSync(password, salt, KEYLEN, { N, r: R, p: P })
  return `scrypt$${N}$${R}$${P}$${salt.toString("hex")}$${hash.toString("hex")}`
}

export function verifyPassword(password: string, stored: string): boolean {
  try {
    const parts = stored.split("$")
    if (parts[0] !== "scrypt") return false
    const [, n, r, p, saltHex, hashHex] = parts
    const salt = Buffer.from(saltHex, "hex")
    const expected = Buffer.from(hashHex, "hex")
    const actual = scryptSync(password, salt, expected.length, {
      N: parseInt(n), r: parseInt(r), p: parseInt(p),
    })
    return timingSafeEqual(actual, expected)
  } catch {
    return false
  }
}
