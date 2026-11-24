// DB-backed OTP storage with hashed codes and atomic attempt/consume operations.
import { platformDb } from "@/lib/db"
import type { OtpCode } from "@prisma/client"

export interface OtpRecord {
  key: string
  codeHash: string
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
}

function toRecord(row: OtpCode): OtpRecord {
  return {
    key: row.key,
    codeHash: row.codeHash,
    identifier: row.identifier,
    normalizedIdentifier: row.normalizedIdentifier,
    userType: row.userType,
    userId: row.userId,
    userEmail: row.userEmail,
    userName: row.userName,
    userRole: row.userRole,
    tenantId: row.tenantId,
    tenantSlug: row.tenantSlug,
    tenantName: row.tenantName,
    employeeId: row.employeeId,
    attempts: row.attempts,
    expiresAt: row.expiresAt,
    createdAt: row.createdAt,
  }
}

function toData(record: OtpRecord, key?: string) {
  return {
    key: key ?? record.key,
    codeHash: record.codeHash,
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
    createdAt: record.createdAt,
  }
}

export async function set(key: string, record: OtpRecord): Promise<void> {
  const data = toData(record, key)
  await platformDb.otpCode.upsert({ where: { key }, create: data, update: data })
}

export async function get(key: string): Promise<OtpRecord | null> {
  const row = await platformDb.otpCode.findUnique({ where: { key } })
  if (!row) return null
  if (row.expiresAt < new Date()) {
    await deleteKey(key)
    return null
  }
  return toRecord(row)
}

export async function incrementAttempts(key: string): Promise<"UPDATED" | "LOCKED" | "NOT_FOUND"> {
  const result = await platformDb.otpCode.updateMany({
    where: { key, expiresAt: { gt: new Date() }, attempts: { lt: 5 } },
    data: { attempts: { increment: 1 } },
  })
  if (result.count === 1) return "UPDATED"
  const existing = await platformDb.otpCode.findUnique({ where: { key }, select: { attempts: true } })
  return existing ? "LOCKED" : "NOT_FOUND"
}

export async function consume(key: string, codeHash: string): Promise<boolean> {
  const result = await platformDb.otpCode.deleteMany({
    where: { key, codeHash, expiresAt: { gt: new Date() }, attempts: { lt: 5 } },
  })
  return result.count === 1
}

export async function deleteKey(key: string): Promise<void> {
  await platformDb.otpCode.deleteMany({ where: { key } })
}

export async function entries(): Promise<Array<[string, OtpRecord]>> {
  await deleteExpired()
  const rows = await platformDb.otpCode.findMany({ where: { expiresAt: { gte: new Date() } } })
  return rows.map((row) => [row.key, toRecord(row)])
}

async function deleteExpired(): Promise<void> {
  await platformDb.otpCode.deleteMany({ where: { expiresAt: { lt: new Date() } } })
}

let lastSweep = 0
export async function sweep(): Promise<void> {
  const now = Date.now()
  if (now - lastSweep < 60_000) return
  lastSweep = now
  await deleteExpired()
}

void sweep().catch(() => {})
export const otpStore = { set, get, incrementAttempts, consume, deleteKey, entries, sweep } as const
