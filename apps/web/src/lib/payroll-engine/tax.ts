import { asNum, round } from "./components"

function ptFromSlabs(earned: number, slabs: Array<{ min?: number; max?: number; amount?: number }>): number {
  for (const s of slabs) {
    const min = asNum(s.min)
    const max = s.max == null ? Infinity : asNum(s.max)
    if (earned > min && earned <= max) return asNum(s.amount)
  }
  return 0
}


// Surcharge with marginal relief (config-driven thresholds; used by TDS).
// ---------------------------------------------------------------------------
function computeSurcharge(
  taxable: number,
  slabs: Array<{ from?: number; rate?: number }>,
  slabTaxFn: (x: number) => number,
): { rate: number; surcharge: number; relief: number } {
  let applicable: { from: number; rate: number } | null = null
  for (const s of slabs) {
    const from = asNum(s.from)
    if (taxable > from) applicable = { from, rate: asNum(s.rate) }
  }
  if (!applicable) return { rate: 0, surcharge: 0, relief: 0 }
  const baseTax = slabTaxFn(taxable)
  const rawSurcharge = (baseTax * applicable.rate) / 100
  const taxAtThreshold = slabTaxFn(applicable.from)
  // Marginal relief: income above the threshold must not be eaten entirely by surcharge
  const capped = Math.min(baseTax + rawSurcharge, taxAtThreshold + (taxable - applicable.from))
  const surcharge = Math.max(0, Math.min(rawSurcharge, capped - baseTax))
  const relief = Math.max(0, rawSurcharge - surcharge)
  return { rate: applicable.rate, surcharge: round(surcharge), relief: round(relief) }
}


export { computeSurcharge }
