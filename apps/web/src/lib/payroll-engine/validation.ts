import { z } from "zod"

export const payrollPeriodSchema = z.string().regex(/^\d{4}-\d{2}$/, "Period must be YYYY-MM").superRefine((value, ctx) => {
  const [year, month] = value.split("-").map(Number)
  if (year < 2000 || year > 2100 || month < 1 || month > 12) {
    ctx.addIssue({ code: "custom", message: "Period must contain a valid year and month" })
  }
})

export const isoDateSchema = z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Date must be YYYY-MM-DD").refine((value) => {
  const parsed = new Date(`${value}T00:00:00.000Z`)
  return !Number.isNaN(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value
}, "Date is not valid")

const nonNegative = z.number().finite().nonnegative()
const rate = nonNegative.max(100)
const upperBound = nonNegative.nullable().optional()
const taxSlab = z.object({ from: nonNegative, to: upperBound, rate }).refine((slab) => slab.to == null || slab.to > slab.from, "Slab upper bound must exceed lower bound")
const ptSlab = z.object({ min: nonNegative, max: upperBound, amount: nonNegative }).refine((slab) => slab.max == null || slab.max > slab.min, "Slab upper bound must exceed lower bound")

export const statutoryConfigSchema = z.record(z.string(), z.unknown()).superRefine((config, ctx) => {
  if (config.enabled !== undefined && typeof config.enabled !== "boolean") {
    ctx.addIssue({ code: "custom", path: ["enabled"], message: "enabled must be a boolean" })
  }
  const numericFields: Array<[string, boolean]> = [
    ["wageCeiling", false], ["employeeRate", true], ["employerRate", true],
    ["epsRate", true], ["epsCeiling", false], ["edliRate", true], ["adminRate", true],
    ["grossCeiling", false], ["standardDeduction", false], ["standardDeductionOld", false],
    ["cessRate", true], ["rate", true], ["employeeAmount", false], ["employerAmount", false],
  ]
  for (const [field, isRate] of numericFields) {
    const value = config[field]
    if (value === undefined) continue
    if (typeof value !== "number" || !Number.isFinite(value) || value < 0 || (isRate && value > 100)) {
      ctx.addIssue({ code: "custom", path: [field], message: `${field} must be a valid non-negative ${isRate ? "rate" : "number"}` })
    }
  }
  for (const field of ["slabs", "slabsOld"]) {
    const value = config[field]
    if (value === undefined) continue
    const taxResult = z.array(taxSlab).safeParse(value)
    const ptResult = z.array(ptSlab).safeParse(value)
    if (!taxResult.success && !ptResult.success) ctx.addIssue({ code: "custom", path: [field], message: "Invalid statutory slabs" })
  }
  if (config.slabsByState !== undefined) {
    const result = z.record(z.string(), z.array(ptSlab)).safeParse(config.slabsByState)
    if (!result.success) ctx.addIssue({ code: "custom", path: ["slabsByState"], message: "Invalid professional-tax slabs" })
  }
})
