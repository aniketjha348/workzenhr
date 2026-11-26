import { db } from "@/lib/db"
import { ApiError, requireTenant, route, assertPayrollStaff } from "@/lib/server/api"

type Row = Array<string | number | null | undefined>

function csv(rows: Row[]): string {
  return rows
    .map((row) =>
      row
        .map((cell) => {
          let value = String(cell ?? "")
          if (/^[=+\-@\t\r]/.test(value)) value = `'${value}`
          return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value
        })
        .join(","),
    )
    .join("\r\n")
}

function lines(raw: string): Array<{ name: string; amount: number }> {
  try {
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

function json(raw: string): Record<string, unknown> {
  try {
    return (JSON.parse(raw) as Record<string, unknown>) || {}
  } catch {
    return {}
  }
}

const round = (n: number) => Math.round(Number.isFinite(n) ? n : 0)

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
  let body = ""
  let filename = ""
  let contentType = "text/csv; charset=utf-8"

  if (type === "ecr") {
    // EPFO Electronic Challan cum Return upload format ("#~#" separated).
    const rows: Row[] = []
    for (const slip of payslips) {
      const earnings = lines(slip.earnings)
      const deductions = lines(slip.deductions)
      const breakup = json(slip.taxBreakup)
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
        const basic = earnings.find((line) => /basic/i.test(line.name))?.amount ?? round(slip.gross * 0.5)
        epfWages = Math.min(round(basic), 15000)
        const deductionPf = deductions.find((line) => /(epf|provident|\bpf\b)/i.test(line.name))?.amount
        epf = deductionPf != null ? round(deductionPf) : round(epfWages * 0.12)
        eps = round((epfWages * 8.33) / 100)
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
    body = rows.map((row) => row.join("#~#")).join("\r\n") + "\r\n"
    filename = `ECR-${period}-${ctx.tenant.slug}.txt`
    contentType = "text/plain; charset=utf-8"
  }

  if (type === "esi") {
    const rows: Row[] = [["Employee Code", "Employee Name", "IP Number", "IP Name", "Gross Wages", "ESI Wages", "EE Contribution (0.75%)", "ER Contribution (3.25%)", "Reason"]]
    for (const slip of payslips) {
      const fullName = `${slip.employee.firstName} ${slip.employee.lastName}`.trim()
      const breakup = json(slip.taxBreakup)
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
    body = csv(rows)
    filename = `ESI-${period}-${ctx.tenant.slug}.csv`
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
    body = csv(rows)
    filename = `BANK-${period}-${ctx.tenant.slug}.csv`
  }

  if (type === "tds") {
    const rows: Row[] = [["Employee Code", "PAN", "Employee Name", "Section", "Amount Paid", "TDS Deducted", "Regime"]]
    for (const slip of payslips) {
      const breakup = json(slip.taxBreakup)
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
    body = csv(rows)
    filename = `TDS-${period}-${ctx.tenant.slug}.csv`
  }

  return new Response(body, {
    headers: {
      "Content-Type": contentType,
      "Content-Disposition": `attachment; filename="${filename}"`,
      "Cache-Control": "no-store",
    },
  })
})
