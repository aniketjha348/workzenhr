// Shared seed helpers: deterministic RNG, date utilities and Prisma client.
import { PrismaClient } from "@prisma/client"

export const db = new PrismaClient()

// deterministic pseudo-random
export function rng(seed: number) {
  let s = seed >>> 0
  return () => {
    s = (s * 1664525 + 1013904223) >>> 0
    return s / 4294967296
  }
}
export const rand = rng(20250707)
export const pick = <T>(arr: T[]): T => arr[Math.floor(rand() * arr.length)]

// date helpers (local-time based, sandbox timezone)
export const DAY = 86400000
export const today = new Date()
today.setHours(0, 0, 0, 0)
export const d = (offsetDays: number) => new Date(today.getTime() + offsetDays * DAY)
export const fmt = (dt: Date) => `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}-${String(dt.getDate()).padStart(2, "0")}`
export const iso = (dt: Date) => dt.toISOString()
export const monthKey = (offsetMonths: number) => {
  const dt = new Date(today.getFullYear(), today.getMonth() + offsetMonths, 1)
  return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}`
}
export const isWeekend = (dt: Date) => dt.getDay() === 0 || dt.getDay() === 6

// Statutory rules come from src/lib/statutory-defaults.ts (shared with
// provisioning) — FY 2025-26 v1 + FY 2026-27 v2, both effective-dated so
// runs resolve the set in force for their period (Mar 2026 → v1, Sep+ → v2).

export interface EmpSeed {
  first: string; last: string; designation: string; dept: string; managerLast?: string
  joinYearsAgo: number; dob: string; gross: number; gender: string; loc: string
}
