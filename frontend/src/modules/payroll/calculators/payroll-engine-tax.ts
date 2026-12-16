// Payroll-engine statutory-detail tax helpers: progressive tax, surcharge, 87A rebate, PT slab (split from payroll-engine.ts).

export function progressiveTax(taxable: number, slabs: { upToAnnualIncome: number; rate: number }[]): number {
  let tax = 0;
  let previousCap = 0;
  const sorted = [...slabs].sort((a, b) => a.upToAnnualIncome - b.upToAnnualIncome);
  for (const slab of sorted) {
    if (taxable <= previousCap) break;
    const upper = Math.min(taxable, slab.upToAnnualIncome);
    tax += (upper - previousCap) * slab.rate;
    previousCap = slab.upToAnnualIncome;
  }
  return Math.max(0, tax);
}

/**
 * Surcharge + marginal relief on a computed slab tax. Marginal relief caps
 * tax+surcharge at (tax at the band threshold) + (income above the threshold),
 * so crossing ₹50L/₹1Cr/₹2Cr never reduces net income.
 */
export function applySurcharge(input: {
  taxable: number;
  baseTax: number;
  slabs: { upToAnnualIncome: number; rate: number }[];
  surchargeSlabs: { upToAnnualIncome: number; rate: number }[];
  marginalRelief: boolean;
}): { surcharge: number; tax: number } {
  if (input.taxable <= 0 || input.surchargeSlabs.length === 0) {
    return { surcharge: 0, tax: input.baseTax };
  }
  const sorted = [...input.surchargeSlabs].sort(
    (a, b) => a.upToAnnualIncome - b.upToAnnualIncome
  );
  let rate = 0;
  let threshold = 0;
  for (let i = 0; i < sorted.length; i++) {
    if (input.taxable <= sorted[i].upToAnnualIncome) {
      rate = sorted[i].rate;
      threshold = i === 0 ? 0 : sorted[i - 1].upToAnnualIncome;
      break;
    }
  }
  if (rate <= 0) return { surcharge: 0, tax: input.baseTax };
  let surcharge = input.baseTax * rate;
  if (input.marginalRelief) {
    const cap = progressiveTax(threshold, input.slabs) + (input.taxable - threshold);
    if (input.baseTax + surcharge > cap) {
      surcharge = Math.max(0, cap - input.baseTax);
    }
  }
  return { surcharge, tax: input.baseTax + surcharge };
}

/**
 * Section 87A rebate. NEW regime: no tax up to ₹12,00,000 total income, rebate
 * capped at ₹60,000, and marginal relief above the limit so the tax does not
 * exceed the income above ₹12,00,000. OLD regime: ₹12,500 up to ₹5,00,000,
 * with no marginal relief. A limit or cap of 0 disables the rebate.
 */
export function applyRebate(input: {
  taxable: number;
  tax: number;
  limitAnnual: number;
  maxRebate: number;
  marginalRelief: boolean;
  /** Income taxed at special rates (e.g. capital gains). The rebate threshold
   *  and marginal relief apply to the normal-rate income only, as required by
   *  the 87A proviso; the special-rate tax itself is not modelled here (the
   *  payroll has no special-rate income source today). */
  excludedIncome?: number;
}): { rebate: number; tax: number } {
  if (input.taxable <= 0 || input.tax <= 0 || input.maxRebate <= 0 || input.limitAnnual <= 0) {
    return { rebate: 0, tax: input.tax };
  }
  const rebateIncome = Math.max(0, input.taxable - Math.max(0, input.excludedIncome ?? 0));
  if (rebateIncome <= input.limitAnnual) {
    const rebate = Math.min(input.tax, input.maxRebate);
    return { rebate, tax: input.tax - rebate };
  }
  if (!input.marginalRelief) return { rebate: 0, tax: input.tax };
  // Marginal relief: tax payable cannot exceed the income above the limit.
  const capped = Math.max(0, Math.min(input.tax, rebateIncome - input.limitAnnual));
  return { rebate: input.tax - capped, tax: capped };
}

export function ptFor(grossMonthly: number, slabs: { upToGrossMonthly: number; amount: number }[]): number {
  if (grossMonthly <= 0 || slabs.length === 0) return 0;
  const sorted = [...slabs].sort((a, b) => a.upToGrossMonthly - b.upToGrossMonthly);
  for (const slab of sorted) {
    if (grossMonthly <= slab.upToGrossMonthly) return slab.amount;
  }
  // Gross above the top configured slab: the top slab amount applies (a
  // missing terminal slab must not make the highest earner pay ₹0 PT).
  return sorted[sorted.length - 1].amount;
}
