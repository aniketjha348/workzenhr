// Single, explicit way to read JSON stored in TEXT columns.
//
// Every JSON column in this schema is a TEXT field that several producers can
// write (routes, seeds, migrations). Treating those strings as trusted is how a
// single bad row turns a dashboard — or the attendance punch path — into a 500.
// `readJson` fails soft to a caller-supplied fallback so a malformed document
// degrades one feature instead of the whole request.
//
// For settings-like documents that must be validated, use readJsonWith(schema):
// an invalid document then yields the fallback rather than half-parsed garbage.

export function readJson<T = Record<string, unknown>>(raw: string | null | undefined, fallback: T): T {
  if (!raw) return fallback
  try {
    const parsed = JSON.parse(raw) as unknown
    return (parsed ?? fallback) as T
  } catch {
    return fallback
  }
}

/** Read a JSON array column; non-arrays (and malformed JSON) yield the fallback. */
export function readJsonArray<T = unknown>(raw: string | null | undefined, fallback: T[] = []): T[] {
  const parsed = readJson<unknown>(raw, fallback)
  return Array.isArray(parsed) ? (parsed as T[]) : fallback
}

/**
 * Strict variant for payloads that MUST be valid (signed webhooks, security
 * decisions). Throws instead of silently defaulting.
 */
export function parseJsonStrict<T = unknown>(raw: string, label = "payload"): T {
  try {
    return JSON.parse(raw) as T
  } catch {
    throw new Error(`Invalid JSON in ${label}`)
  }
}

/**
 * Validated read: returns the parsed document only when it matches the schema,
 * otherwise the fallback. Use this for settings/feature-flag style documents
 * where a half-valid object would change behaviour.
 */
export function readJsonWith<T>(raw: string | null | undefined, schema: { safeParse: (value: unknown) => { success: boolean; data?: T } }, fallback: T): T {
  if (!raw) return fallback
  try {
    const parsed = JSON.parse(raw) as unknown
    const result = schema.safeParse(parsed)
    return result.success && result.data !== undefined ? result.data : fallback
  } catch {
    return fallback
  }
}
