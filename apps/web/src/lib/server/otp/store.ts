// ---------------------------------------------------------------------------
// OTP store — DB-backed (Prisma OtpCode).
//
// In-memory storage made OTP delivery fail ~50% of the time whenever the ALB
// hit a second ECS task (OTP sent to task A, verified against task B) and
// restarted tasks lost all valid codes. Rows are keyed by canonical key and
// carry the 5-minute TTL in the DB, so every task and restart sees the same
// codes.
// ---------------------------------------------------------------------------
import { db } from "@/lib/db"
import type { OtpCode } from "@prisma/client"

export interface OtpRecord {
  key: string
  code: string
  identifier: string
  normalizedIdentifier: string
  userType: string
  userId: string
  userEmail: string
  userName: string
  userRole: string
  tenantId: string | null
  tenantSlug: string | null
  tenantName: string | null
  employeeId: string | null
  attempts: number
  expiresAt: Date
  createdAt: Date
  storeKeys?: string[]
}

function toRecord(r: OtpCode): OtpRecord {
  return {
    key: r.key,
    code: r.code,
    identifier: r.identifier,
    normalizedIdentifier: r.normalizedIdentifier,
    userType: r.userType,
    userId: r.userId,
    userEmail: r.userEmail,
    userName: r.userName,
    userRole: r.userRole,
    tenantId: r.tenantId ?? null,
    tenantSlug: r.tenantSlug ?? null,
    tenantName: r.tenantName ?? null,
    employeeId: r.employeeId ?? null,
    attempts: r.attempts,
    expiresAt: r.expiresAt,
    createdAt: r.createdAt,
  }
}

function toData(record: OtpRecord, key?: string) {
  return {
    key: key ?? record.key,
    code: record.code,
    identifier: record.identifier,
    normalizedIdentifier: record.normalizedIdentifier,
    userType: record.userType,
    userId: record.userId,
    userEmail: record.userEmail,
    userName: record.userName,
    userRole: record.userRole,
    tenantId: record.tenantId,
    tenantSlug: record.tenantSlug,
    tenantName: record.tenantName,
    employeeId: record.employeeId,
    attempts: record.attempts,
    expiresAt: record.expiresAt,
    createdAt: record.createdAt ?? new Date(),
  }
}

export async function set(key: string, record: OtpRecord): Promise<void> {
  const data = toData(record, key)
  await db.otpCode.upsert({ where: { key }, create: data, update: data })
}

export async function get(key: string): Promise<OtpRecord | null> {
  const row = await db.otpCode.findUnique({ where: { key } })
  if (!row) return null
  if (row.expiresAt < new Date()) {
    await deleteKey(key)
    return null
  }
  return toRecord(row)
}

export async function deleteKey(key: string): Promise<void> {
  await db.otpCode.deleteMany({ where: { key } })
}

export async function entries(): Promise<Array<[string, OtpRecord]>> {
  await deleteExpired()
  const rows = await db.otpCode.findMany({ where: { expiresAt: { gte: new Date() } } })
  return rows.map((r) => [r.key, toRecord(r)])
}

async function deleteExpired(): Promise<void> {
  await db.otpCode.deleteMany({ where: { expiresAt: { lt: new Date() } } })
}

let lastSweep = 0
export async function sweep(): Promise<void> {
  const now = Date.now()
  if (now - lastSweep < 60_000) return
  lastSweep = now
  await deleteExpired()
}

void sweep().catch(() => {})

// Back-compat API shape for callers that treat the store as an object.
export const otpStore = { set, get, deleteKey, entries, sweep } as const
