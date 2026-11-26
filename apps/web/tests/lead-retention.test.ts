import { describe, expect, test } from "bun:test"
import {
  DEFAULT_LEAD_RETENTION_DAYS,
  isLeadPiiRedacted,
  leadRetentionCutoff,
  leadRetentionDays,
  redactLeadActor,
  redactLeadMeta,
} from "../src/lib/lead-retention"

describe("lead retention window", () => {
  test("defaults to 180 days and honours a positive override", () => {
    expect(DEFAULT_LEAD_RETENTION_DAYS).toBe(180)
    expect(leadRetentionDays({} as NodeJS.ProcessEnv)).toBe(180)
    expect(leadRetentionDays({ LEAD_RETENTION_DAYS: "45" } as NodeJS.ProcessEnv)).toBe(45)
  })

  test("invalid or non-positive overrides fall back to the default", () => {
    for (const value of ["0", "-5", "abc", ""]) {
      expect(leadRetentionDays({ LEAD_RETENTION_DAYS: value } as NodeJS.ProcessEnv)).toBe(180)
    }
  })

  test("cutoff is exactly the retention window before now", () => {
    const now = new Date("2026-11-26T00:00:00.000Z")
    expect(leadRetentionCutoff(30, now).toISOString()).toBe("2026-10-27T00:00:00.000Z")
  })
})

describe("lead PII redaction", () => {
  const meta = JSON.stringify({
    leadName: "Asha Rao",
    email: "asha@example.com",
    phone: "9876543210",
    orgName: "Acme",
    teamSize: "51-200 employees",
    preferredSlot: "Tomorrow 11:00 AM",
    requestedAt: "2026-01-01T10:00:00.000Z",
  })

  test("drops every contact field but keeps non-identifying booking facts", () => {
    const out = JSON.parse(redactLeadMeta(meta))
    expect(out.piiPurged).toBe(true)
    expect(out.requestedAt).toBe("2026-01-01T10:00:00.000Z")
    expect(out.teamSize).toBe("51-200 employees")
    const serialized = JSON.stringify(out)
    for (const pii of ["Asha", "asha@example.com", "9876543210", "Acme", "preferredSlot"]) {
      expect(serialized).not.toContain(pii)
    }
  })

  test("malformed meta is discarded instead of partially retained", () => {
    const out = JSON.parse(redactLeadMeta("not-json"))
    expect(out).toEqual({ piiPurged: true, requestedAt: null, teamSize: null })
    expect(isLeadPiiRedacted(redactLeadMeta("not-json"))).toBe(true)
  })

  test("already-purged rows are detected", () => {
    expect(isLeadPiiRedacted(meta)).toBe(false)
    expect(isLeadPiiRedacted(null)).toBe(false)
    expect(isLeadPiiRedacted(redactLeadMeta(meta))).toBe(true)
  })

  test("actor email becomes a stable hash with no address left", () => {
    const first = redactLeadActor("Asha@Example.com ")
    expect(first).toBe(redactLeadActor("asha@example.com"))
    expect(first).toMatch(/^redacted:[a-f0-9]{12}$/)
    expect(first).not.toContain("@")
  })
})
