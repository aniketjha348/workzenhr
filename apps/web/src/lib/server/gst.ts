// ---------------------------------------------------------------------------
// GST (India) — every checkout and invoice carries a real tax breakup.
// Prices in the catalog are exclusive of GST; the amount charged includes it.
// Intra-state supply → CGST + SGST (9% + 9%); inter-state → IGST (18%).
// ---------------------------------------------------------------------------

export const GST_RATE = 18
/** State of the supplier (WorkZenHR). Overridable per deployment. */
export function sellerState(): string {
  return (process.env.SELLER_STATE || "KA").toUpperCase().slice(0, 2)
}

export interface GstBreakup {
  baseAmount: number
  rate: number
  cgst: number
  sgst: number
  igst: number
  total: number
  placeOfSupply: string
  interState: boolean
}

function normalizeState(state?: string | null): string | null {
  const value = (state || "").trim().toUpperCase()
  return /^[A-Z]{2}$/.test(value) ? value : null
}

/**
 * Computes the tax on a pre-tax amount. `buyerState` is the place of supply;
 * when unknown we bill intra-state from the seller's state, which is the
 * conservative default (the buyer's GSTIN can be captured to change it).
 */
export function computeGst(baseAmount: number, buyerState?: string | null): GstBreakup {
  const base = Math.max(0, Math.round(baseAmount))
  const seller = sellerState()
  const buyer = normalizeState(buyerState)
  const interState = !!buyer && buyer !== seller
  const placeOfSupply = buyer || seller
  if (base === 0) {
    return { baseAmount: 0, rate: GST_RATE, cgst: 0, sgst: 0, igst: 0, total: 0, placeOfSupply, interState }
  }
  if (interState) {
    const igst = Math.round((base * GST_RATE) / 100)
    return { baseAmount: base, rate: GST_RATE, cgst: 0, sgst: 0, igst, total: base + igst, placeOfSupply, interState }
  }
  const cgst = Math.round((base * (GST_RATE / 2)) / 100)
  const sgst = cgst
  return { baseAmount: base, rate: GST_RATE, cgst, sgst, igst: 0, total: base + cgst + sgst, placeOfSupply, interState }
}

/**
 * Derives a tax breakup from a total that already includes GST. Used for
 * platform-recorded manual payments where only the settled amount is known.
 */
export function reverseGst(totalAmount: number, buyerState?: string | null): GstBreakup {
  const total = Math.max(0, Math.round(totalAmount))
  const base = Math.round(total / (1 + GST_RATE / 100))
  const computed = computeGst(base, buyerState)
  // Absorb rounding drift into the base so base + tax === total exactly.
  const drift = total - computed.total
  return { ...computed, baseAmount: computed.baseAmount + drift, total }
}

export function gstBreakupJson(breakup: GstBreakup): string {
  return JSON.stringify({
    baseAmount: breakup.baseAmount,
    rate: breakup.rate,
    cgst: breakup.cgst,
    sgst: breakup.sgst,
    igst: breakup.igst,
    total: breakup.total,
    placeOfSupply: breakup.placeOfSupply,
    interState: breakup.interState,
  })
}
