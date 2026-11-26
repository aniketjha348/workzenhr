// The statutory/employment defaults, named once.
//
// These values used to exist three times: a Zod .default(), a Prisma @default and
// the seed. Nothing kept them in agreement, so changing one silently changed
// payroll tax for every new employee.
//
// RULE (enforced by tests/implicit-contracts.test.ts): the Prisma schema is the
// ONLY layer that applies them. Request schemas leave these fields optional, so
// there is exactly one place to change a default and no way for the layers to
// disagree. The constants below exist so tests and UI can refer to the values.

export const DEFAULT_TAX_REGIME = "NEW" as const
export const DEFAULT_EMPLOYMENT_STATUS = "ACTIVE" as const
export const DEFAULT_EMPLOYMENT_TYPE = "FULL_TIME" as const

/** Defaults that exist in the Prisma schema and must match this map. */
export const SCHEMA_DEFAULT_PARITY: Record<string, string> = {
  taxRegime: DEFAULT_TAX_REGIME,
  employmentStatus: DEFAULT_EMPLOYMENT_STATUS,
  employmentType: DEFAULT_EMPLOYMENT_TYPE,
}
