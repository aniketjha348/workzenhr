// Tenant-scoped payroll revision lifecycle. Never edits an existing revision.
import { db } from "@/lib/db"
import { ApiError } from "@/lib/server/api"
import { readJson } from "@/lib/server/json"
import {
  buildPayrollSnapshot,
  parseSnapshot,
  serializeSnapshot,
  snapshotHash,
} from "./payroll-revisions"

export async function createRevision(input: {
  tenantId: string
  payrollRunId: string
  actorEmail: string
  changeSummary?: string
}) {
  return db.$transaction(async (tx) => {
    const run = await tx.payrollRun.findFirst({
      where: { id: input.payrollRunId, tenantId: input.tenantId },
    })
    if (!run) throw new ApiError(404, "Payroll run not found")
    if (run.status === "PAID" || run.status === "CANCELLED") {
      throw new ApiError(409, "Paid or cancelled runs cannot be revised", "RUN_LOCKED")
    }
    const payslips = await tx.payslip.findMany({
      where: { tenantId: input.tenantId, payrollRunId: input.payrollRunId },
      include: { employee: { select: { employeeCode: true } } },
      orderBy: { employee: { employeeCode: "asc" } },
    })
    if (payslips.length === 0) throw new ApiError(409, "Run has no payslips yet", "RUN_NOT_READY")

    const last = await tx.payrollRevision.findFirst({
      where: { tenantId: input.tenantId, payrollRunId: input.payrollRunId },
      orderBy: { version: "desc" },
    })
    const snapshot = buildPayrollSnapshot({
      period: run.period,
      employeeCount: run.employeeCount,
      totalGross: run.totalGross,
      totalDeductions: run.totalDeductions,
      totalNet: run.totalNet,
      ruleStamps: readJson<Record<string, unknown>>(run.note || "{}", {}),
      payslips,
    })
    const hash = snapshotHash(snapshot)
    if (last?.snapshotHash === hash) {
      throw new ApiError(409, "No changes since the last revision", "NO_OP_REVISION")
    }
    const revision = await tx.payrollRevision.create({
      data: {
        tenantId: input.tenantId,
        payrollRunId: input.payrollRunId,
        version: (last?.version ?? 0) + 1,
        status: "DRAFT",
        snapshot: serializeSnapshot(snapshot),
        snapshotHash: hash,
        changeSummary: input.changeSummary ?? null,
        preparedBy: input.actorEmail,
      },
    })
    return revision
  })
}

export async function getRevision(input: { tenantId: string; revisionId: string }) {
  const revision = await db.payrollRevision.findFirst({
    where: { id: input.revisionId, tenantId: input.tenantId },
    include: { reviews: { orderBy: { createdAt: "asc" } } },
  })
  if (!revision) throw new ApiError(404, "Payroll revision not found")
  return { ...revision, snapshotData: parseSnapshot(revision.snapshot) }
}

export async function listRevisions(input: { tenantId: string; payrollRunId: string }) {
  return db.payrollRevision.findMany({
    where: { tenantId: input.tenantId, payrollRunId: input.payrollRunId },
    orderBy: { version: "desc" },
    include: { reviews: { orderBy: { createdAt: "asc" } } },
  })
}

export function compareRevisions(a: ReturnType<typeof parseSnapshot>, b: ReturnType<typeof parseSnapshot>) {
  const byEmployee = (s: ReturnType<typeof parseSnapshot>) => new Map(s.rows.map((r) => [r.employeeId, r]))
  const aMap = byEmployee(a)
  const bMap = byEmployee(b)
  const changes: Array<{ employeeId: string; field: string; from: unknown; to: unknown }> = []
  for (const [employeeId, rowB] of bMap) {
    const rowA = aMap.get(employeeId)
    if (!rowA) { changes.push({ employeeId, field: "row", from: null, to: rowB }); continue }
    for (const field of ["gross", "totalEarnings", "totalDeductions", "netPay"] as const) {
      if (rowA[field] !== rowB[field]) changes.push({ employeeId, field, from: rowA[field], to: rowB[field] })
    }
  }
  for (const employeeId of aMap.keys()) if (!bMap.has(employeeId)) changes.push({ employeeId, field: "row", from: aMap.get(employeeId), to: null })
  return { totalsFrom: a.totals, totalsTo: b.totals, changes }
}
