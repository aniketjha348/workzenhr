import { describe, expect, test } from "bun:test"
import { validatePayRunRows, type ValidationEmployee } from "../src/lib/payroll-engine/validators"

const row = (over: Partial<ValidationEmployee> = {}): ValidationEmployee => ({
  employeeId: "e1",
  employeeCode: "EMP001",
  netPay: 50000,
  pan: "ABCDE1234F",
  uan: "100000000001",
  bankAccountNumber: "1234567890",
  bankIfsc: "HDFC0001234",
  ...over,
})

describe("payroll pre-lock validators", () => {
  test("clean row has no flags", () => {
    expect(validatePayRunRows([row()])).toEqual([])
  })

  test("flags negative net and missing statutory/bank identifiers", () => {
    const flags = validatePayRunRows([row({ netPay: -1, pan: "", uan: null, bankAccountNumber: "", bankIfsc: "" })])
    expect(flags.map((f) => f.code)).toEqual(["NEGATIVE_NET", "MISSING_PAN", "MISSING_UAN", "MISSING_BANK"])
    expect(flags.every((f) => f.blocking)).toBe(true)
  })

  test("flags more than 20 percent variance", () => {
    expect(validatePayRunRows([row({ netPay: 60000, previousNetPay: 50000 })])).toEqual([])
    const flags = validatePayRunRows([row({ netPay: 61000, previousNetPay: 50000 })])
    expect(flags.map((f) => f.code)).toEqual(["HIGH_VARIANCE"])
  })
})
