import { db } from "@/lib/db"
import { ApiError, requireTenant, route } from "@/lib/server/api"

const HTML_ESCAPES: Record<string, string> = { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }
const escape = (value: unknown): string =>
  String(value ?? "").replace(/[&<>"']/g, (char) => HTML_ESCAPES[char] ?? char)

const inr = (amount: number): string => `₹${new Intl.NumberFormat("en-IN").format(Math.round(Number(amount) || 0))}`

function parseLines(raw: string): Array<{ name: string; amount: number }> {
  try {
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed.filter((line) => line && typeof line.name === "string") : []
  } catch {
    return []
  }
}

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const payslip = await db.payslip.findFirst({
    where: { id, tenantId: tid },
    include: {
      employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, email: true, pan: true, uan: true, bankAccountNumber: true, bankIfsc: true, bankName: true, department: { select: { name: true } }, designation: { select: { title: true } }, joiningDate: true } },
      payrollRun: { select: { period: true, status: true } },
    },
  })
  if (!payslip) throw new ApiError(404, "Payslip not found")

  const isPayrollStaff = ["OWNER", "HR_ADMIN", "PAYROLL_ADMIN", "HR_MANAGER"].includes(ctx.user.role)
  const isOwn = Boolean(ctx.user.employeeId) && ctx.user.employeeId === payslip.employeeId
  if (!isPayrollStaff && !isOwn) throw new ApiError(403, "You can only download your own payslip", "NO_PERMISSION")
  // Employees see a payslip only after payroll is marked paid.
  if (!isPayrollStaff && payslip.payrollRun.status !== "PAID") {
    throw new ApiError(409, "This payslip has not been published yet", "PAYSLIP_NOT_PUBLISHED")
  }

  const earnings = parseLines(payslip.earnings)
  const deductions = parseLines(payslip.deductions)
  const breakup = (() => {
    try { return JSON.parse(payslip.taxBreakup) as Record<string, unknown> } catch { return {} }
  })()
  const tds = (breakup.TDS || {}) as Record<string, unknown>
  const pt = (breakup.PT || {}) as Record<string, unknown>
  const employee = payslip.employee
  const rows = Math.max(earnings.length, deductions.length)

  const lineRows = Array.from({ length: rows }, (_, index) => {
    const earning = earnings[index]
    const deduction = deductions[index]
    return `<tr>
      <td>${escape(earning?.name || "")}</td>
      <td class="num">${earning ? inr(earning.amount) : ""}</td>
      <td>${escape(deduction?.name || "")}</td>
      <td class="num">${deduction ? inr(deduction.amount) : ""}</td>
    </tr>`
  }).join("")

  const company = ctx.tenant.name
  const html = `<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Payslip ${escape(employee.employeeCode)} · ${escape(payslip.payrollRun.period)}</title>
<style>
  * { box-sizing: border-box; }
  body { font-family: -apple-system, "Segoe UI", Arial, sans-serif; color: #111827; margin: 0; padding: 32px; background: #f9fafb; }
  .sheet { max-width: 820px; margin: 0 auto; background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; padding: 32px; }
  h1 { font-size: 20px; margin: 0; }
  .muted { color: #6b7280; font-size: 12px; }
  .head { display: flex; justify-content: space-between; gap: 24px; border-bottom: 2px solid #0f766e; padding-bottom: 16px; margin-bottom: 20px; }
  .grid { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 6px 24px; font-size: 13px; margin-bottom: 20px; }
  .grid div span { color: #6b7280; display: inline-block; min-width: 120px; }
  table { width: 100%; border-collapse: collapse; font-size: 13px; }
  th, td { text-align: left; padding: 8px 10px; border-bottom: 1px solid #e5e7eb; }
  th { background: #f3f4f6; font-size: 12px; text-transform: uppercase; letter-spacing: .04em; color: #374151; }
  .num { text-align: right; font-variant-numeric: tabular-nums; }
  tfoot td { font-weight: 700; background: #f9fafb; }
  .net { margin-top: 20px; display: flex; justify-content: space-between; align-items: center; background: #ecfdf5; border: 1px solid #a7f3d0; padding: 14px 18px; border-radius: 6px; }
  .net strong { font-size: 20px; }
  .foot { margin-top: 24px; font-size: 11px; color: #6b7280; }
  .actions { max-width: 820px; margin: 0 auto 12px; text-align: right; }
  @media print { body { background: #fff; padding: 0; } .sheet { border: 0; } .actions { display: none; } }
</style></head>
<body>
<div class="actions"><button onclick="window.print()" style="padding:8px 16px;border-radius:6px;border:1px solid #0f766e;background:#0f766e;color:#fff;cursor:pointer">Print / Save PDF</button></div>
<div class="sheet">
  <div class="head">
    <div>
      <h1>${escape(company)}</h1>
      <div class="muted">Payslip for ${escape(payslip.payrollRun.period)}</div>
    </div>
    <div class="muted" style="text-align:right">
      Status: ${escape(payslip.payrollRun.status)}<br>
      Generated: ${escape(new Date(payslip.generatedAt).toLocaleDateString("en-IN"))}
    </div>
  </div>

  <div class="grid">
    <div><span>Employee</span>${escape(employee.firstName)} ${escape(employee.lastName)}</div>
    <div><span>Employee code</span>${escape(employee.employeeCode)}</div>
    <div><span>Department</span>${escape(employee.department?.name || "—")}</div>
    <div><span>Designation</span>${escape(employee.designation?.title || "—")}</div>
    <div><span>Date of joining</span>${escape(employee.joiningDate)}</div>
    <div><span>PAN</span>${escape(employee.pan || "—")}</div>
    <div><span>UAN</span>${escape(employee.uan || "—")}</div>
    <div><span>Bank</span>${escape(employee.bankName || "—")} ${escape(employee.bankAccountNumber ? `· ${employee.bankAccountNumber}` : "")} ${escape(employee.bankIfsc || "")}</div>
  </div>

  <table>
    <thead><tr><th>Earnings</th><th class="num">Amount</th><th>Deductions</th><th class="num">Amount</th></tr></thead>
    <tbody>${lineRows}</tbody>
    <tfoot><tr>
      <td>Total earnings</td><td class="num">${inr(payslip.totalEarnings)}</td>
      <td>Total deductions</td><td class="num">${inr(payslip.totalDeductions)}</td>
    </tr></tfoot>
  </table>

  <div class="net"><span>Net pay</span><strong>${inr(payslip.netPay)}</strong></div>

  <div class="foot">
    TDS: ${escape(tds.regime || "NEW")} regime, projected annual tax ${tds.annualTax != null ? inr(Number(tds.annualTax)) : "—"}, monthly ${tds.monthly != null ? inr(Number(tds.monthly)) : "—"}${tds.ytdTds ? ` (YTD already deducted ${inr(Number(tds.ytdTds))})` : ""}.<br>
    Professional tax${pt.state ? ` (${escape(pt.state)})` : ""}: ${pt.amount != null ? inr(Number(pt.amount)) : "—"}. Loss-of-pay days: ${escape(Number(breakup.lopDays) || 0)}.<br>
    This is a computer-generated payslip and does not require a signature. Statutory deductions follow the tenant's configured payroll rules for the period.
  </div>
</div>
</body></html>`

  const download = new URL(req.url).searchParams.get("download") === "1"
  return new Response(html, {
    headers: {
      "Content-Type": "text/html; charset=utf-8",
      "Cache-Control": "no-store",
      ...(download ? { "Content-Disposition": `attachment; filename="payslip-${employee.employeeCode}-${payslip.payrollRun.period}.html"` } : {}),
    },
  })
})
