import { describe, expect, test } from "bun:test"
import { buildPayslipPdf, payslipToPdfData } from "../src/lib/server/payslip-pdf"
import { parsePayslipLines } from "../src/lib/server/payslip"
import type { LoadedPayslip } from "../src/lib/server/payslip"

const sampleData = {
  company: "Acme Pvt Ltd",
  period: "2026-01",
  status: "PAID",
  generatedAt: "2026-02-01T00:00:00.000Z",
  employeeCode: "WZ-0042",
  employeeName: "Asha Nair",
  department: "Engineering",
  designation: "Senior Engineer",
  joiningDate: "2023-04-10",
  pan: "ABCDE1234F",
  uan: "101234567890",
  bank: "HDFC Bank · 123456789012 · HDFC0000123",
  earnings: [{ name: "Basic", amount: 50000 }, { name: "HRA", amount: 20000 }],
  deductions: [{ name: "EPF", amount: 1800 }, { name: "PT", amount: 200 }],
  totalEarnings: 70000,
  totalDeductions: 2000,
  netPay: 68000,
  tdsRegime: "NEW",
  tdsAnnual: 120000,
  tdsMonthly: 10000,
  tdsYtd: 20000,
  ptState: "MH",
  ptAmount: 200,
  lopDays: 1,
}

const sampleRow = {
  id: "ps_1",
  tenantId: "t_1",
  employeeId: "e_1",
  payrollRunId: "r_1",
  gross: 70000,
  totalEarnings: 70000,
  totalDeductions: 2000,
  netPay: 68000,
  earnings: JSON.stringify(sampleData.earnings),
  deductions: JSON.stringify(sampleData.deductions),
  taxBreakup: JSON.stringify({ TDS: { regime: "NEW", annualTax: 120000, monthly: 10000, ytdTds: 20000 }, PT: { state: "MH", amount: 200 }, lopDays: 1 }),
  generatedAt: new Date("2026-02-01T00:00:00Z"),
  employee: {
    id: "e_1", firstName: "Asha", lastName: "Nair", employeeCode: "WZ-0042", email: "asha@acme.test",
    pan: "ABCDE1234F", uan: "101234567890", bankAccountNumber: "123456789012", bankIfsc: "HDFC0000123", bankName: "HDFC Bank",
    department: { name: "Engineering" }, designation: { title: "Senior Engineer" }, joiningDate: "2023-04-10",
  },
  payrollRun: { period: "2026-01", status: "PAID" },
} as unknown as LoadedPayslip

const decode = (bytes: Uint8Array) => Buffer.from(bytes).toString("latin1")

/** pdfkit writes text as hex strings inside TJ arrays; join and hex-decode them. */
const pdfText = (bytes: Uint8Array): string => {
  const raw = decode(bytes)
  let out = ""
  for (const match of raw.matchAll(/<([0-9A-Fa-f]+)>/g)) {
    const hex = match[1]
    for (let i = 0; i + 1 < hex.length; i += 2) out += String.fromCharCode(parseInt(hex.slice(i, i + 2), 16))
  }
  return out
}

describe("PAYSLIP-PDF-01 true PDF payslips", () => {
  test("produces a valid single-page PDF document", async () => {
    const pdf = await buildPayslipPdf(sampleData)
    const text = decode(pdf)
    expect(text.startsWith("%PDF-")).toBe(true)
    expect(text.trimEnd().endsWith("%%EOF")).toBe(true)
    expect(text).toContain("/Type /Page")
  })

  test("renders employee identity, line items and net pay as real text", async () => {
    const pdf = await buildPayslipPdf(sampleData)
    const text = pdfText(pdf)
    expect(text).toContain("Acme Pvt Ltd")
    expect(text).toContain("WZ-0042")
    expect(text).toContain("Asha Nair")
    expect(text).toContain("Basic")
    expect(text).toContain("EPF")
    expect(text).toContain("68,000")
    expect(text).toContain("computer-generated payslip")
  })

  test("amounts use the Rs. prefix and never wrap inside their column", async () => {
    const pdf = await buildPayslipPdf(sampleData)
    const text = pdfText(pdf)
    expect(text).toContain("Rs. 68,000")
    expect(text).toContain("Rs. 50,000")
    expect(text).toContain("Rs. 1,800")
  })

  test("payslipToPdfData maps the DB row: lines, breakup, bank and fallbacks", () => {
    const data = payslipToPdfData(sampleRow, "Acme Pvt Ltd")
    expect(data.company).toBe("Acme Pvt Ltd")
    expect(data.period).toBe("2026-01")
    expect(data.employeeCode).toBe("WZ-0042")
    expect(data.earnings).toEqual([{ name: "Basic", amount: 50000 }, { name: "HRA", amount: 20000 }])
    expect(data.tdsMonthly).toBe(10000)
    expect(data.ptState).toBe("MH")
    expect(data.lopDays).toBe(1)
    expect(data.bank).toContain("HDFC0000123")
  })

  test("malformed line JSON and missing breakup fail safe to empty/zero", () => {
    expect(parsePayslipLines("not json")).toEqual([])
    expect(parsePayslipLines('{"x":1}')).toEqual([])
    const broken = { ...sampleRow, earnings: "not json", taxBreakup: "{" } as unknown as LoadedPayslip
    const data = payslipToPdfData(broken, "Acme")
    expect(data.earnings).toEqual([])
    expect(data.tdsAnnual).toBeNull()
    expect(data.lopDays).toBe(0)
  })
})
