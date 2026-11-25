import { afterEach, describe, expect, setSystemTime, test } from "bun:test"
import { localNow } from "../src/lib/time-ist"
import { leaveYearFor, leaveYearRange, proratedEntitlement } from "../src/lib/leave-year"

afterEach(() => setSystemTime())

describe("workspace-local dates", () => {
  test("IST is on the next day while UTC is still on the previous one", () => {
    setSystemTime(new Date("2026-01-31T19:00:00Z")) // 00:30 IST, 1 Feb
    expect(localNow("Asia/Kolkata").date).toBe("2026-02-01")
    expect(localNow("UTC").date).toBe("2026-01-31")
  })

  test("midnight is reported as 00:00, never 24:00", () => {
    setSystemTime(new Date("2026-02-01T18:30:00Z")) // 00:00 IST, 2 Feb
    const now = localNow("Asia/Kolkata")
    expect(now.date).toBe("2026-02-02")
    expect(now.time).toBe("00:00")
  })

  test("missing tenant timezone falls back to IST", () => {
    setSystemTime(new Date("2026-01-31T19:00:00Z"))
    expect(localNow(undefined).date).toBe("2026-02-01")
  })
})

describe("fiscal leave year", () => {
  test("April fiscal year rolls over on 1 April", () => {
    expect(leaveYearFor("2026-03-31", "APRIL")).toBe(2025)
    expect(leaveYearFor("2026-04-01", "APRIL")).toBe(2026)
    expect(leaveYearFor("2026-12-31", "APRIL")).toBe(2026)
  })

  test("calendar year is the default", () => {
    expect(leaveYearFor("2026-01-01")).toBe(2026)
    expect(leaveYearFor("2026-12-31", null)).toBe(2026)
  })

  test("ranges cover the full year", () => {
    expect(leaveYearRange(2026, "APRIL")).toEqual({ start: "2026-04-01", end: "2027-03-31" })
    expect(leaveYearRange(2026)).toEqual({ start: "2026-01-01", end: "2026-12-31" })
  })

  test("mid-year joiners get the remaining whole months", () => {
    // April-start year, joining in October → Oct–Mar = 6 of 12 months.
    expect(proratedEntitlement(24, "2026-10-15", 2026, "APRIL")).toBe(12)
  })

  test("joining before the year or after it is handled", () => {
    expect(proratedEntitlement(24, "2025-01-10", 2026, "APRIL")).toBe(24)
    expect(proratedEntitlement(24, "2027-05-01", 2026, "APRIL")).toBe(0)
  })
})
