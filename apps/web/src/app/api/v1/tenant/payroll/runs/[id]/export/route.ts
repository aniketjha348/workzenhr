import { readJson } from "@/lib/server/json"
import { db } from "@/lib/db"
import { ApiError, requireTenant, route, assertPayrollStaff } from "@/lib/server/api"
import { toCsvRows } from "@/lib/server/csv"
import { localNow } from "@/lib/time-ist"
import { pickEffectiveRules, readTaxBreakup } from "@/lib/payroll-engine"

type Row = Array<string | number | null | undefined>


function lines(raw: string): Array<{ name: string; amount: number }> {
  try {
    const parsed = readJson<Record<string, unknown>>(raw, {})
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

const round = (n: number) => Math.round(Number.isFinite(n) ? n : 0)

/**
 * Honesty banner: these exports are internal worksheets computed from tenant
 * data, not the government's official file formats. Every file says so in its
 * first line and its filename, so a preview can never be mistaken for (or
 * accidentally uploaded as) a statutory filing.
 */
function previewBanner(label: string, period: string, timezone?: string): string {
  // The banner date is a business date: use the workspace clock, not UTC.
  const stamp = localNow(timezone).date
  return `# WORKZENHR PREVIEW — ${label}: internal worksheet, NOT an official statutory filing. Verify against the official portal format before any submission. Period ${period}, generated ${stamp}.\r\n`
}

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id
  const type = (new URL(req.url).searchParams.get("type") || "").toLowerCase()
  if (!["ecr", "esi", "bank", "tds"].includes(type)) {
    throw new ApiError(422, "type must be one of: ecr, esi, bank, tds", "INVALID_EXPORT_TYPE")
  }

  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  const payslips = await db.payslip.findMany({
    where: { payrollRunId: id, tenantId: tid },
    include: { employee: true },
    orderBy: { employee: { employeeCode: "asc" } },
  })
  if (payslips.length === 0) throw new ApiError(409, "This run has no payslips to export")

  const period = run.period
  // The legacy fallback below must reproduce the tenant's own EPF settings, not
  // a hardcoded ceiling: EPF ceilings change by notification (15k → 25k).
  const ruleRows = await db.payrollRule.findMany({ where: { tenantId: tid, isActive: true } })
  const { map: exportRules } = pickEffectiveRules(ruleRows, period)
  const epfCfg = (exportRules.EPF || {}) as { epsCeiling?: number; epsRate?: number; employeeRate?: number; wageCeiling?: number }
  let reconstructedRows = 0
  let body = ""
  let filename = ""
  let contentType = "text/csv; charset=utf-8"

  if (type === "ecr") {
    // EPFO Electronic Challan cum Return upload format ("#~#" separated).
    const rows: Row[] = []
    for (const slip of payslips) {
      const earnings = lines(slip.earnings)
      const deductions = lines(slip.deductions)
      const { breakup } = readTaxBreakup(slip.taxBreakup)
      const epfBlock = (breakup.EPF && typeof breakup.EPF === "object" ? breakup.EPF : null) as Record<string, unknown> | null

      let epfWages: number
      let epf: number
      let eps: number
      let diff: number
      if (epfBlock && typeof epfBlock.amount === "number") {
        const epfEnabled = epfBlock.enabled !== false
        epfWages = epfEnabled ? round(Number(epfBlock.wage) || 0) : 0
        epf = epfEnabled ? round(epfBlock.amount) : 0
        const employer = (epfBlock.employer && typeof epfBlock.employer === "object" ? epfBlock.employer : {}) as Record<string, unknown>
        eps = epfEnabled ? round(Number(employer.eps) || 0) : 0
        diff = epfEnabled ? (typeof employer.epf === "number" ? round(employer.epf) : Math.max(0, epf - eps)) : 0
      } else {
        // Legacy payslip without an EPF block. Reconstruct it from the tenant's
        // OWN rule config (ceiling, EPS rate, employee rate) and record that the
        // row was reconstructed, so the banner can say so.
        reconstructedRows++
        const basic = earnings.find((line) => /basic/i.test(line.name))?.amount ?? round(slip.gross * 0.5)
        const ceiling = Number(epfCfg.wageCeiling) || Number(epfCfg.epsCeiling) || 15000
        const epsCeiling = Number(epfCfg.epsCeiling) || ceiling
        const epsRate = Number(epfCfg.epsRate) || 8.33
        const employeeRate = Number(epfCfg.employeeRate) || 12
        epfWages = Math.min(round(basic), ceiling)
        const deductionPf = deductions.find((line) => /(epf|provident|\bpf\b)/i.test(line.name))?.amount
        epf = deductionPf != null ? round(deductionPf) : round((epfWages * employeeRate) / 100)
        eps = round((Math.min(epfWages, epsCeiling) * epsRate) / 100)
        diff = Math.max(0, epf - eps)
      }
      const epsWages = epfWages
      const edliWages = epfWages
      const ncp = round(Number(breakup.lopDays) || 0)
      rows.push([
        slip.employee.uan || "",
        `${slip.employee.firstName} ${slip.employee.lastName}`.trim(),
        round(slip.gross),
        epfWages,
        epsWages,
        edliWages,
        epf,
        eps,
        diff,
        ncp,
        0,
      ])
    }
    body = previewBanner("EPF ECR", period, ctx.tenant.timezone) +
      (reconstructedRows > 0
        ? `# WARNING: ${reconstructedRows} row(s) were reconstructed from legacy payslips that carry no EPF split. Re-check their EPS/EPF before filing.\r\n`
        : "") +
      rows.map((row) => row.join("#~#")).join("\r\n") + "\r\n"
    filename = `ECR-${period}-${ctx.tenant.slug}-preview.txt`
    contentType = "text/plain; charset=utf-8"
  }

  if (type === "esi") {
    const rows: Row[] = [["Employee Code", "Employee Name", "IP Number", "IP Name", "Gross Wages", "ESI Wages", "EE Contribution (0.75%)", "ER Contribution (3.25%)", "Reason"]]
    for (const slip of payslips) {
      const fullName = `${slip.employee.firstName} ${slip.employee.lastName}`.trim()
      const { breakup } = readTaxBreakup(slip.taxBreakup)
      const esiBlock = (breakup.ESI && typeof breakup.ESI === "object" ? breakup.ESI : null) as Record<string, unknown> | null
      const earnedWages = round(Number(breakup.grossEarned ?? slip.gross))

      if (esiBlock && typeof esiBlock.applicable === "boolean") {
        const esiEnabled = esiBlock.enabled !== false
        if (!esiEnabled || !esiBlock.applicable) {
          rows.push([
            slip.employee.employeeCode,
            fullName,
            slip.employee.esiNumber || "",
            slip.employee.firstName,
            earnedWages,
            0,
            0,
            0,
            esiEnabled ? "Above ESI wage ceiling" : "ESI rule disabled",
          ])
          continue
        }
        rows.push([
          slip.employee.employeeCode,
          fullName,
          slip.employee.esiNumber || "",
          slip.employee.firstName,
          earnedWages,
          earnedWages,
          round(Number(esiBlock.amount) || 0),
          round(Number(esiBlock.employerAmount) || 0),
          slip.employee.esiNumber ? "" : "ESI number missing",
        ])
        continue
      }

      // Legacy fallback for payslips generated before taxBreakup.ESI was recorded.
      if (earnedWages > 21000) {
        rows.push([slip.employee.employeeCode, fullName, slip.employee.esiNumber || "", slip.employee.firstName, earnedWages, 0, 0, 0, "Above ESI wage ceiling"])
        continue
      }
      rows.push([
        slip.employee.employeeCode,
        fullName,
        slip.employee.esiNumber || "",
        slip.employee.firstName,
        earnedWages,
        earnedWages,
        round(earnedWages * 0.0075),
        round(earnedWages * 0.0325),
        slip.employee.esiNumber ? "" : "ESI number missing",
      ])
    }
    body = previewBanner("ESI contribution worksheet", period, ctx.tenant.timezone) + toCsvRows(rows)
    filename = `ESI-${period}-${ctx.tenant.slug}-preview.csv`
  }

  if (type === "bank") {
    const rows: Row[] = [["Employee Code", "Beneficiary Name", "Account Number", "IFSC", "Bank", "Amount", "Narration"]]
    for (const slip of payslips) {
      const employee = slip.employee
      const complete = Boolean(employee.bankAccountNumber && employee.bankIfsc)
      rows.push([
        employee.employeeCode,
        `${employee.firstName} ${employee.lastName}`.trim(),
        employee.bankAccountNumber || "",
        employee.bankIfsc || "",
        employee.bankName || "",
        round(slip.netPay),
        complete ? `SAL ${period}` : "MISSING BANK DETAILS",
      ])
    }
    body = previewBanner("Bank transfer worksheet", period, ctx.tenant.timezone) + toCsvRows(rows)
    filename = `BANK-${period}-${ctx.tenant.slug}-preview.csv`
  }

  if (type === "tds") {
    const rows: Row[] = [["Employee Code", "PAN", "Employee Name", "Section", "Amount Paid", "TDS Deducted", "Regime"]]
    for (const slip of payslips) {
      const { breakup } = readTaxBreakup(slip.taxBreakup)
      const tds = (breakup.TDS || {}) as Record<string, unknown>
      rows.push([
        slip.employee.employeeCode,
        slip.employee.pan || "",
        `${slip.employee.firstName} ${slip.employee.lastName}`.trim(),
        "192B",
        round(slip.totalEarnings),
        round(Number(tds.monthly) || 0),
        String(tds.regime || slip.employee.taxRegime || "NEW"),
      ])
    }
    body = previewBanner("TDS (Form 24Q) worksheet", period, ctx.tenant.timezone) + toCsvRows(rows)
    filename = `TDS-${period}-${ctx.tenant.slug}-preview.csv`
  }

  return new Response(body, {
    headers: {
      "Content-Type": contentType,
      "Content-Disposition": `attachment; filename="${filename}"`,
      "Cache-Control": "no-store",
    },
  })
})
