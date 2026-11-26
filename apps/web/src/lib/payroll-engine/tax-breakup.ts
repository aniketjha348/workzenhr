// ---------------------------------------------------------------------------
// The payslip tax breakup is a de-facto public contract.
//
// It is written by the payroll engine into `Payslip.taxBreakup` (a TEXT column)
// and read back by the PDF renderer and the statutory exports. Before this
// module existed, each reader carried its own `JSON.parse` + `as any`, so a
// renamed key silently degraded a statutory worksheet into a plausible-looking
// guess. Everything that reads a breakup goes through `readTaxBreakup()`.
// ---------------------------------------------------------------------------
import { z } from "zod"

const money = z.number().finite()

export const taxBreakupSchema = z
  .object({
    EPF: z
      .object({
        enabled: z.boolean().optional(),
        wage: money.optional(),
        amount: money.optional(),
        epsCeiling: money.optional(),
        employer: z
          .object({ eps: money.optional(), epf: money.optional(), edli: money.optional(), admin: money.optional() })
          .partial()
          .optional(),
      })
      .partial()
      .optional(),
    ESI: z
      .object({
        applicable: z.boolean().optional(),
        wage: money.optional(),
        amount: money.optional(),
        employerAmount: money.optional(),
      })
      .partial()
      .optional(),
    PT: z.object({ state: z.string().optional(), amount: money.optional() }).partial().optional(),
    TDS: z
      .object({
        regime: z.string().optional(),
        annualGross: money.optional(),
        annualTax: money.optional(),
        monthly: money.optional(),
        ytdTds: money.optional(),
        standardDeduction: money.optional(),
      })
      .partial()
      .optional(),
    GRATUITY: z.object({ amount: money.optional() }).partial().optional(),
    LWF: z.object({ amount: money.optional() }).partial().optional(),
    grossEarned: money.optional(),
    lopDays: money.optional(),
    /** Rule version stamps ({ EPF: { version, effectiveFrom } }). */
    rules: z.record(z.string(), z.unknown()).optional(),
  })
  .passthrough()

export type PayslipTaxBreakup = z.infer<typeof taxBreakupSchema>

export interface ParsedTaxBreakup {
  breakup: PayslipTaxBreakup
  /** false = absent/malformed/legacy row: readers must not invent numbers. */
  reliable: boolean
}

/**
 * Parses a stored breakup. Never throws: a legacy or corrupt row returns
 * `reliable: false` so the caller can fall back *visibly* instead of silently
 * producing a wrong statutory figure.
 */
export function readTaxBreakup(raw: string | null | undefined): ParsedTaxBreakup {
  if (!raw) return { breakup: {}, reliable: false }
  let parsed: unknown
  try {
    parsed = JSON.parse(raw)
  } catch {
    return { breakup: {}, reliable: false }
  }
  const result = taxBreakupSchema.safeParse(parsed)
  if (!result.success) return { breakup: {}, reliable: false }
  return { breakup: result.data, reliable: true }
}

/** True when the payslip carries the computed EPF employer split. */
export function hasComputedEpf(breakup: PayslipTaxBreakup): boolean {
  return typeof breakup.EPF?.employer?.eps === "number"
}
