// WorkZen HR — pricing engine core (pure, integer paise, client-safe).
//
// Extracted from pricing.ts so the PUBLIC marketing pricing catalog can
// compute live quotes in the browser without pulling server modules
// (db/ApiError) into the client bundle. pricing.ts re-exports everything
// here and adds the throwing route-handler variant.
//
// Models:
//   FIXED_PER_SEAT   billable seats × perSeatMonthlyPaise (no volume discount)
//   GRADUATED_TIERS  each seat range has its own rate (opt-in, never default)
//
// Included seats are free; seats beyond `maxSeats` are rejected (upgrade).

export type PricingModel = "FIXED_PER_SEAT" | "GRADUATED_TIERS";
export type AnnualPolicy = "TWELVE_MONTHS" | "TWO_MONTHS_FREE" | "CUSTOM";

export interface PricingTier {
  /** First seat covered by this tier (1-based, contiguous). */
  fromSeats: number;
  /** Last seat covered; null = open-ended top tier. */
  toSeats: number | null;
  perSeatMonthlyPaise: number;
}

export interface PlanPricing {
  pricingModel: PricingModel;
  perSeatMonthlyPaise: number;
  perSeatYearlyPaise: number;
  includedSeats: number;
  maxSeats: number;
  annualPolicy: AnnualPolicy;
  tiers: PricingTier[];
}

export type PriceOutcome =
  | { ok: true; amountPaise: number; billableSeats: number; effectivePerSeatPaise: number }
  | { ok: false; code: "SEAT_LIMIT" | "INVALID_CONFIG"; message: string };

const isNonNegInt = (v: number) => Number.isInteger(v) && v >= 0;

/** Explicit rupees → paise conversion (never reinterpret an integer). */
export function rupeesToPaise(rupees: number): number {
  if (!Number.isFinite(rupees) || rupees < 0) throw new Error("Amount must be a non-negative number.");
  return Math.round(rupees * 100);
}

export function paiseToRupees(paise: number): number {
  if (!Number.isInteger(paise) || paise < 0) throw new Error("Paise must be a non-negative integer.");
  return paise / 100;
}

export function validatePlanPricing(p: PlanPricing): string[] {
  const errors: string[] = [];
  if (p.pricingModel !== "FIXED_PER_SEAT" && p.pricingModel !== "GRADUATED_TIERS") {
    errors.push("Unknown pricing model.");
  }
  if (!isNonNegInt(p.perSeatMonthlyPaise)) errors.push("perSeatMonthlyPaise must be a non-negative integer (paise).");
  if (!isNonNegInt(p.perSeatYearlyPaise)) errors.push("perSeatYearlyPaise must be a non-negative integer (paise).");
  if (!isNonNegInt(p.includedSeats)) errors.push("includedSeats must be a non-negative integer.");
  if (!isNonNegInt(p.maxSeats) || p.maxSeats < 1) errors.push("maxSeats must be at least 1.");
  if (p.maxSeats < p.includedSeats) errors.push("maxSeats cannot be below includedSeats.");
  if (p.annualPolicy === "CUSTOM" && p.perSeatYearlyPaise <= 0) {
    errors.push("The CUSTOM annual policy needs a yearly per-seat price.");
  }

  if (p.pricingModel === "GRADUATED_TIERS") {
    if (p.tiers.length === 0) errors.push("GRADUATED_TIERS needs at least one tier.");
    let expectedFrom = 1;
    p.tiers.forEach((tier, i) => {
      if (!isNonNegInt(tier.perSeatMonthlyPaise)) errors.push(`Tier ${i + 1}: rate must be a non-negative integer.`);
      if (tier.fromSeats !== expectedFrom) errors.push(`Tier ${i + 1}: fromSeats must be ${expectedFrom} (tiers are contiguous).`);
      if (tier.toSeats === null) {
        if (i !== p.tiers.length - 1) errors.push("Only the last tier may be open-ended.");
      } else if (!isNonNegInt(tier.toSeats) || tier.toSeats < tier.fromSeats) {
        errors.push(`Tier ${i + 1}: invalid toSeats.`);
      } else {
        expectedFrom = tier.toSeats + 1;
      }
    });
    if (p.tiers.length && p.tiers[p.tiers.length - 1].toSeats !== null) {
      errors.push("The last tier must be open-ended (toSeats: null).");
    }
  }
  return errors;
}

/** Seats that are charged: active employees above the included seats. */
export function billableSeats(activeEmployees: number, includedSeats: number): number {
  if (!isNonNegInt(activeEmployees)) throw new Error("activeEmployees must be a non-negative integer.");
  if (!isNonNegInt(includedSeats)) throw new Error("includedSeats must be a non-negative integer.");
  return Math.max(0, activeEmployees - includedSeats);
}

function graduatedAmount(tiers: PricingTier[], billable: number): number {
  let total = 0;
  for (const tier of tiers) {
    if (billable < tier.fromSeats) break;
    const upper = tier.toSeats ?? billable;
    const seats = Math.max(0, Math.min(billable, upper) - tier.fromSeats + 1);
    total += seats * tier.perSeatMonthlyPaise;
  }
  return total;
}

export function monthlyPrice(p: PlanPricing, activeEmployees: number): PriceOutcome {
  if (!isNonNegInt(activeEmployees)) {
    return { ok: false, code: "INVALID_CONFIG", message: "activeEmployees must be a non-negative integer." };
  }
  const errors = validatePlanPricing(p);
  if (errors.length) return { ok: false, code: "INVALID_CONFIG", message: errors.join(" ") };
  if (activeEmployees > p.maxSeats) {
    return { ok: false, code: "SEAT_LIMIT", message: `This plan allows up to ${p.maxSeats} employees. Upgrade to add more.` };
  }
  const billable = billableSeats(activeEmployees, p.includedSeats);
  const amountPaise =
    p.pricingModel === "FIXED_PER_SEAT" ? billable * p.perSeatMonthlyPaise : graduatedAmount(p.tiers, billable);
  // Absurd seat/rate combinations must fail closed rather than silently
  // losing paise precision past Number.MAX_SAFE_INTEGER.
  if (!Number.isSafeInteger(amountPaise)) {
    return { ok: false, code: "INVALID_CONFIG", message: "The computed amount is outside the safe range." };
  }
  return {
    ok: true,
    amountPaise,
    billableSeats: billable,
    effectivePerSeatPaise: activeEmployees > 0 ? Math.round(amountPaise / activeEmployees) : 0,
  };
}

export function yearlyPrice(p: PlanPricing, activeEmployees: number): PriceOutcome {
  const monthly = monthlyPrice(p, activeEmployees);
  if (!monthly.ok) return monthly;
  const amountPaise =
    p.annualPolicy === "TWELVE_MONTHS"
      ? monthly.amountPaise * 12
      : p.annualPolicy === "TWO_MONTHS_FREE"
        ? monthly.amountPaise * 10
        : monthly.billableSeats * p.perSeatYearlyPaise;
  if (!Number.isSafeInteger(amountPaise)) {
    return { ok: false, code: "INVALID_CONFIG", message: "The computed amount is outside the safe range." };
  }
  return { ...monthly, amountPaise };
}
