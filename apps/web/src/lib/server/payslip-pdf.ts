// True PDF payslip generation with pdfkit. Standard PDF fonts (Helvetica) use
// WinAnsi encoding, which has no ₹ glyph — amounts are rendered as "Rs. …"
// so the file renders identically in every viewer.
import { readTaxBreakup } from "@/lib/payroll-engine"
import PDFDocument from "pdfkit"
import { parsePayslipLines } from "./payslip"
import type { LoadedPayslip } from "./payslip"

export interface PayslipPdfData {
  company: string
  period: string
  status: string
  generatedAt: Date | string
  employeeCode: string
  employeeName: string
  department: string
  designation: string
  joiningDate: string
  pan: string
  uan: string
  bank: string
  earnings: Array<{ name: string; amount: number }>
  deductions: Array<{ name: string; amount: number }>
  totalEarnings: number
  totalDeductions: number
  netPay: number
  tdsRegime: string
  tdsAnnual: number | null
  tdsMonthly: number | null
  tdsYtd: number | null
  ptState: string
  ptAmount: number | null
  lopDays: number
}

const PAGE_LEFT = 40
const PAGE_RIGHT = 555
const TEAL = "#0f766e"
const INK = "#111827"
const MUTED = "#6b7280"
const LINE = "#e5e7eb"

const inr = (amount: number): string => `Rs. ${new Intl.NumberFormat("en-IN").format(Math.round(Number(amount) || 0))}`

export function payslipToPdfData(payslip: LoadedPayslip, company: string): PayslipPdfData {
  // One shared reader: a legacy/corrupt breakup yields {} instead of throwing,
  // and the statutory keys below are the documented contract.
  const breakup = readTaxBreakup(payslip.taxBreakup).breakup as Record<string, unknown>
  const tds = (breakup.TDS || {}) as Record<string, unknown>
  const pt = (breakup.PT || {}) as Record<string, unknown>
  const e = payslip.employee
  return {
    company,
    period: payslip.payrollRun.period,
    status: payslip.payrollRun.status,
    generatedAt: payslip.generatedAt,
    employeeCode: e.employeeCode,
    employeeName: `${e.firstName} ${e.lastName}`,
    department: e.department?.name || "—",
    designation: e.designation?.title || "—",
    joiningDate: e.joiningDate,
    pan: e.pan || "—",
    uan: e.uan || "—",
    bank: [e.bankName, e.bankAccountNumber ? `· ${e.bankAccountNumber}` : "", e.bankIfsc || ""].filter(Boolean).join(" ") || "—",
    earnings: parsePayslipLines(payslip.earnings),
    deductions: parsePayslipLines(payslip.deductions),
    totalEarnings: payslip.totalEarnings,
    totalDeductions: payslip.totalDeductions,
    netPay: payslip.netPay,
    tdsRegime: typeof tds.regime === "string" ? tds.regime : "NEW",
    tdsAnnual: tds.annualTax != null ? Number(tds.annualTax) : null,
    tdsMonthly: tds.monthly != null ? Number(tds.monthly) : null,
    tdsYtd: tds.ytdTds != null ? Number(tds.ytdTds) : null,
    ptState: typeof pt.state === "string" ? pt.state : "",
    ptAmount: pt.amount != null ? Number(pt.amount) : null,
    lopDays: Number(breakup.lopDays) || 0,
  }
}

/** Render the payslip as a real PDF (A4). Resolves with the PDF bytes. */
export function buildPayslipPdf(data: PayslipPdfData): Promise<Uint8Array> {
  return new Promise((resolve, reject) => {
    // compress:false keeps the text layer greppable (and testable); payslips
    // are one page so the size penalty is negligible.
    const doc = new PDFDocument({ size: "A4", margin: 0, compress: false })
    const chunks: Buffer[] = []
    doc.on("data", (chunk: Buffer) => chunks.push(chunk))
    doc.on("end", () => resolve(new Uint8Array(Buffer.concat(chunks))))
    doc.on("error", reject)

    const label = (text: string, x: number, y: number) => {
      doc.font("Helvetica").fontSize(8).fillColor(MUTED).text(text.toUpperCase(), x, y, { characterSpacing: 0.4, lineBreak: false })
    }
    const value = (text: string, x: number, y: number, width = 230) => {
      doc.font("Helvetica").fontSize(10).fillColor(INK).text(text || "—", x, y + 10, { width, lineBreak: false })
    }

    // ---- header ----
    doc.font("Helvetica-Bold").fontSize(18).fillColor(INK).text(data.company, PAGE_LEFT, 44, { lineBreak: false })
    doc.font("Helvetica").fontSize(10).fillColor(MUTED).text(`Payslip for ${data.period}`, PAGE_LEFT, 68, { lineBreak: false })
    doc.font("Helvetica").fontSize(9).fillColor(MUTED)
      .text(`Status: ${data.status}`, PAGE_RIGHT - 180, 46, { width: 180, align: "right", lineBreak: false })
      .text(`Generated: ${new Date(data.generatedAt).toLocaleDateString("en-IN")}`, PAGE_RIGHT - 180, 60, { width: 180, align: "right", lineBreak: false })
    doc.moveTo(PAGE_LEFT, 92).lineTo(PAGE_RIGHT, 92).lineWidth(2).strokeColor(TEAL).stroke()

    // ---- employee details: two columns, four rows ----
    const col2 = 320
    let y = 104
    label("Employee", PAGE_LEFT, y); value(data.employeeName, PAGE_LEFT, y)
    label("Employee code", col2, y); value(data.employeeCode, col2, y)
    y += 30
    label("Department", PAGE_LEFT, y); value(data.department, PAGE_LEFT, y)
    label("Designation", col2, y); value(data.designation, col2, y)
    y += 30
    label("Date of joining", PAGE_LEFT, y); value(data.joiningDate, PAGE_LEFT, y)
    label("PAN", col2, y); value(data.pan, col2, y)
    y += 30
    label("UAN", PAGE_LEFT, y); value(data.uan, PAGE_LEFT, y)
    label("Bank", col2, y); value(data.bank, col2, y, 235)
    y += 44

    // ---- earnings / deductions table ----
    const cEarn = PAGE_LEFT
    const cEarnAmt = 240 // right-aligned amount column, right edge at 320
    const cDed = 330
    const cDedAmt = 465 // right-aligned amount column, right edge at 555
    const rows = Math.max(data.earnings.length, data.deductions.length, 1)
    const rowH = 18
    const tableH = 22 + rows * rowH + 22

    doc.rect(PAGE_LEFT, y, PAGE_RIGHT - PAGE_LEFT, 20).fill("#f3f4f6")
    doc.font("Helvetica-Bold").fontSize(8).fillColor("#374151")
      .text("EARNINGS", cEarn, y + 6, { characterSpacing: 0.5, lineBreak: false })
      .text("AMOUNT", cEarnAmt, y + 6, { width: 80, align: "right", characterSpacing: 0.5, lineBreak: false })
      .text("DEDUCTIONS", cDed, y + 6, { characterSpacing: 0.5, lineBreak: false })
      .text("AMOUNT", cDedAmt, y + 6, { width: 90, align: "right", characterSpacing: 0.5, lineBreak: false })
    y += 20

    for (let i = 0; i < rows; i++) {
      const earning = data.earnings[i]
      const deduction = data.deductions[i]
      doc.font("Helvetica").fontSize(10).fillColor(INK)
      if (earning) {
        doc.text(earning.name, cEarn, y + 5, { width: 190, ellipsis: true, lineBreak: false })
        doc.text(inr(earning.amount), cEarnAmt, y + 5, { width: 80, align: "right", lineBreak: false })
      }
      if (deduction) {
        doc.text(deduction.name, cDed, y + 5, { width: 125, ellipsis: true, lineBreak: false })
        doc.text(inr(deduction.amount), cDedAmt, y + 5, { width: 90, align: "right", lineBreak: false })
      }
      doc.moveTo(PAGE_LEFT, y + rowH).lineTo(PAGE_RIGHT, y + rowH).lineWidth(0.5).strokeColor(LINE).stroke()
      y += rowH
    }

    doc.rect(PAGE_LEFT, y, PAGE_RIGHT - PAGE_LEFT, 22).fill("#f9fafb")
    doc.font("Helvetica-Bold").fontSize(10).fillColor(INK)
      .text("Total earnings", cEarn, y + 6, { lineBreak: false })
      .text(inr(data.totalEarnings), cEarnAmt, y + 6, { width: 80, align: "right", lineBreak: false })
      .text("Total deductions", cDed, y + 6, { lineBreak: false })
      .text(inr(data.totalDeductions), cDedAmt, y + 6, { width: 90, align: "right", lineBreak: false })
    y += 34

    // ---- net pay band ----
    doc.rect(PAGE_LEFT, y, PAGE_RIGHT - PAGE_LEFT, 44).fill("#ecfdf5")
    doc.rect(PAGE_LEFT, y, PAGE_RIGHT - PAGE_LEFT, 44).lineWidth(1).strokeColor("#a7f3d0").stroke()
    doc.font("Helvetica").fontSize(10).fillColor(MUTED).text("NET PAY", PAGE_LEFT + 18, y + 15, { characterSpacing: 0.5, lineBreak: false })
    doc.font("Helvetica-Bold").fontSize(18).fillColor(INK).text(inr(data.netPay), PAGE_RIGHT - 220, y + 10, { width: 202, align: "right", lineBreak: false })
    y += 60

    // ---- statutory notes ----
    const notes = [
      `TDS: ${data.tdsRegime} regime, projected annual tax ${data.tdsAnnual != null ? inr(data.tdsAnnual) : "—"}, monthly ${data.tdsMonthly != null ? inr(data.tdsMonthly) : "—"}${data.tdsYtd ? ` (YTD already deducted ${inr(data.tdsYtd)})` : ""}.`,
      `Professional tax${data.ptState ? ` (${data.ptState})` : ""}: ${data.ptAmount != null ? inr(data.ptAmount) : "—"}. Loss-of-pay days: ${data.lopDays}.`,
      "This is a computer-generated payslip and does not require a signature. Statutory deductions follow the configured payroll rules for the period.",
    ]
    doc.font("Helvetica").fontSize(8.5).fillColor(MUTED).list(notes, { width: PAGE_RIGHT - PAGE_LEFT })

    doc.end()
  })
}
