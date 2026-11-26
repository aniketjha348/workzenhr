import { PrismaClient } from "@prisma/client"
const db = new PrismaClient()
const period = "2026-05"
const runs = await db.payrollRun.findMany({ where: { period }, select: { id: true, tenantId: true } })
for (const run of runs) {
  await db.payslip.deleteMany({ where: { payrollRunId: run.id } })
  await db.payrollRun.delete({ where: { id: run.id } })
  console.log("removed legacy fixture", run.id)
}
await db.$disconnect()
