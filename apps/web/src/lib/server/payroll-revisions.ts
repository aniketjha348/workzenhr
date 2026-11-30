// Payroll revision snapshots and immutable history helpers.
// Snapshot content is derived once and hashed; revisions are never mutated.
import { createHash } from "node:crypto"

export interface PayslipSnapshotRow {
  employeeId: string
  employeeCode?: string
  gross: number
  totalEarnings: number
  totalDeductions: number
  netPay: number
  earnings: unknown
  deductions: unknown
  taxBreakup: unknown
  structureId?: string | null
}

export interface PayrollSnapshot {
  schemaVersion: 1
  period: string
  totals: { employeeCount: number; gross: number; deductions: number; net: number }
  ruleStamps: Record<string, unknown>
  rows: PayslipSnapshotRow[]
}

export function buildPayrollSnapshot(input: {
  period: string
  employeeCount: number
  totalGross: number
  totalDeductions: number
  totalNet: number
  ruleStamps: Record<string, unknown>
  payslips: Array<{
    employeeId: string
    gross: number
    totalEarnings: number
    totalDeductions: number
    netPay: number
    earnings: string
    deductions: string
    taxBreakup: string
    structureId?: string | null
    employee?: { employeeCode?: string }
  }>
}): PayrollSnapshot {
  const rows: PayslipSnapshotRow[] = input.payslips.map((p) => ({
    employeeId: p.employeeId,
    employeeCode: p.employee?.employeeCode,
    gross: p.gross,
    totalEarnings: p.totalEarnings,
    totalDeductions: p.totalDeductions,
    netPay: p.netPay,
    earnings: safeJson(p.earnings, []),
    deductions: safeJson(p.deductions, []),
    taxBreakup: safeJson(p.taxBreakup, {}),
    structureId: p.structureId ?? null,
  }))
  return {
    schemaVersion: 1,
    period: input.period,
    totals: {
      employeeCount: input.employeeCount,
      gross: input.totalGross,
      deductions: input.totalDeductions,
      net: input.totalNet,
    },
    ruleStamps: input.ruleStamps,
    rows,
  }
}

function safeJson(raw: string, fallback: unknown): unknown {
  try { return JSON.parse(raw) } catch { return fallback }
}

function canonicalize(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(canonicalize)
  if (value && typeof value === "object") {
    const out: Record<string, unknown> = {}
    for (const key of Object.keys(value as Record<string, unknown>).sort()) {
      out[key] = canonicalize((value as Record<string, unknown>)[key])
    }
    return out
  }
  return value
}

export function snapshotHash(snapshot: PayrollSnapshot): string {
  // Recursive key ordering makes the hash sensitive to nested payslip changes
  // while remaining independent of object insertion order.
  const canonical = JSON.stringify(canonicalize(snapshot))
  return createHash("sha256").update(canonical).digest("hex")
}

export function serializeSnapshot(snapshot: PayrollSnapshot): string {
  return JSON.stringify(snapshot)
}

export function parseSnapshot(raw: string): PayrollSnapshot {
  const parsed = JSON.parse(raw) as PayrollSnapshot
  if (!parsed || parsed.schemaVersion !== 1 || !Array.isArray(parsed.rows)) {
    throw new Error("Unsupported payroll snapshot schema")
  }
  return parsed
}

export type PayrollRevisionStatus = "DRAFT" | "SUBMITTED" | "REJECTED" | "APPROVED" | "LOCKED"
export const REVIEWABLE_STATUSES: PayrollRevisionStatus[] = ["SUBMITTED"]
export const LOCKED_REVISION_STATUSES: PayrollRevisionStatus[] = ["APPROVED", "LOCKED"]
