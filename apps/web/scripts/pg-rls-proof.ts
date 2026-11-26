// ---------------------------------------------------------------------------
// P0-2 proof on REAL PostgreSQL: row-level security is what makes a worker
// without tenant context fatal, so prove it here instead of trusting SQLite.
// ---------------------------------------------------------------------------
import { db, platformDb } from "@/lib/db"
import { runWithTenantContext } from "@/lib/server/tenant-context"

function short(message: unknown): string {
  return String(message).split("\n")[0]!.slice(0, 130)
}

async function attempt(label: string, run: () => Promise<unknown>): Promise<string> {
  try {
    const value = await run()
    return label + " → OK " + JSON.stringify(value)
  } catch (e) {
    return label + " → threw " + short((e as Error).message)
  }
}

const blank = () => console.log("")

const acme = await platformDb.tenant.findFirst({ where: { slug: "acme" }, select: { id: true, name: true } })
if (!acme) throw new Error("seed the postgres database first")
console.log("tenant under test: " + acme.name + " (" + acme.id + ")")

const me = (await platformDb.$queryRawUnsafe<Array<{ u: string; s: boolean }>>(
  "select current_user as u, (select usesuper from pg_user where usename = current_user) as s",
))[0]!
console.log("connected as " + me.u + "  superuser=" + me.s + (me.s ? "  (RLS BYPASSED — unusable for this test)" : "  (RLS applies)"))

console.log("")
console.log("A. WITHOUT tenant context")
console.log("  " + (await attempt("raw select count(*) from employee", () => platformDb.$queryRawUnsafe("select count(*)::int as n from employee"))))
console.log("  " + (await attempt("db.employee.findMany({where:{tenantId}})", () => db.employee.findMany({ where: { tenantId: acme.id }, select: { id: true } }))))
console.log("  " + (await attempt("db.payrollRun.count({where:{tenantId}})", () => db.payrollRun.count({ where: { tenantId: acme.id } }))))

const scoped = await runWithTenantContext(acme.id, async () => ({
  employees: await db.employee.count({ where: { tenantId: acme.id } }),
  structures: await db.salaryStructure.count({ where: { tenantId: acme.id } }),
  attendance: await db.attendanceRecord.count({ where: { tenantId: acme.id } }),
  runs: await db.payrollRun.count({ where: { tenantId: acme.id } }),
}))
console.log("")
console.log("B. INSIDE runWithTenantContext(acme): " + JSON.stringify(scoped))

const insertSql =
  "insert into payroll_run (id, tenant_id, period, status, employee_count, total_gross, total_deductions, total_net) values ('rls_probe', '" +
  acme.id +
  "', '2099-01', 'DRAFT', 0, 0, 0, 0)"
console.log("")
console.log("C. " + (await attempt("raw INSERT payroll_run without tenant context", () => platformDb.$executeRawUnsafe(insertSql))))

console.log("")
console.log("D. " + (await attempt("unscoped DRAFT-run scan", () => db.payrollRun.findMany({ where: { status: "DRAFT", employeeCount: 0 }, select: { id: true } }))))

blank()
await platformDb.$disconnect()
