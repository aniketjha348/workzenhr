// Chapter VI-A age helpers and old-regime age-band slabs (split from chapter-vi-a.ts).

/** Completed years on the given "YYYY-MM-DD" date (birthday-inclusive), or
 *  null for missing/invalid DOB. */
export function ageInYears(dateOfBirth: string | null | undefined, asOf: string): number | null {
  if (!dateOfBirth) return null;
  const dob = new Date(`${dateOfBirth}T00:00:00`);
  const at = new Date(`${asOf}T00:00:00`);
  if (Number.isNaN(dob.getTime()) || Number.isNaN(at.getTime())) return null;
  const beforeBirthday =
    at.getMonth() < dob.getMonth() || (at.getMonth() === dob.getMonth() && at.getDate() < dob.getDate());
  return at.getFullYear() - dob.getFullYear() - (beforeBirthday ? 1 : 0);
}

/** 60+ on the given date (80D senior cap, 80TTB, senior basic exemption). */
export function isSeniorCitizen(dateOfBirth: string | null | undefined, asOf: string): boolean {
  const age = ageInYears(dateOfBirth, asOf);
  return age !== null && age >= 60;
}

/** 80+ on the given date (very-senior basic exemption ₹5L, old regime). */
export function isVerySeniorCitizen(dateOfBirth: string | null | undefined, asOf: string): boolean {
  const age = ageInYears(dateOfBirth, asOf);
  return age !== null && age >= 80;
}

export type AgeBand = "GENERAL" | "SENIOR" | "VERY_SENIOR";

export function ageBandFor(dateOfBirth: string | null | undefined, asOf: string): AgeBand {
  const age = ageInYears(dateOfBirth, asOf);
  if (age === null || age < 60) return "GENERAL";
  return age >= 80 ? "VERY_SENIOR" : "SENIOR";
}

/**
 * Old-regime slabs for an age band: senior citizens (60+) get a ₹3,00,000
 * basic exemption and very seniors (80+) ₹5,00,000, replacing the general
 * ₹2,50,000 nil band. Exemption amounts are configuration (rule config
 * fields), defaulting to the statutory ₹3L/₹5L. Slabs whose cap falls at or
 * below the new exemption are subsumed by the nil band and dropped; a
 * schedule whose first slab is not a 0% band is returned unchanged.
 */
export function slabsForAgeBand(
  slabs: { upToAnnualIncome: number; rate: number }[],
  band: AgeBand,
  exemptions?: { senior?: number; verySenior?: number }
): { upToAnnualIncome: number; rate: number }[] {
  if (band === "GENERAL" || slabs.length === 0) return slabs;
  const first = slabs[0]!;
  if (first.rate !== 0) return slabs;
  const exemption = band === "VERY_SENIOR" ? (exemptions?.verySenior ?? 500000) : (exemptions?.senior ?? 300000);
  if (!(exemption > first.upToAnnualIncome)) return slabs;
  const rest = slabs.slice(1).filter((s) => s.upToAnnualIncome > exemption);
  return [{ upToAnnualIncome: exemption, rate: 0 }, ...rest];
}
