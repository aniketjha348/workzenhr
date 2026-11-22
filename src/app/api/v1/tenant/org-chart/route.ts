import { db } from "@/lib/db"
import { ok, requireTenant, route } from "@/lib/server/api"

// Reporting hierarchy + org chart (tenant-scoped)
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "org:read")
  const tid = ctx.tenant.id
  const employees = await db.employee.findMany({
    where: { tenantId: tid, deletedAt: null },
    select: { id: true, firstName: true, lastName: true, employeeCode: true, managerId: true, departmentId: true, designationId: true, employmentStatus: true },
    orderBy: { joiningDate: "asc" },
  })
  const [depts, desigs] = await Promise.all([
    db.department.findMany({ where: { tenantId: tid }, select: { id: true, name: true, headId: true } }),
    db.designation.findMany({ where: { tenantId: tid }, select: { id: true, title: true, level: true } }),
  ])
  const deptMap = new Map(depts.map((d) => [d.id, d.name]))
  const desigMap = new Map(desigs.map((d) => [d.id, d.title]))

  const nodes = employees.map((e) => ({
    id: e.id,
    name: `${e.firstName} ${e.lastName}`,
    code: e.employeeCode,
    title: e.designationId ? desigMap.get(e.designationId) || "—" : "—",
    department: e.departmentId ? deptMap.get(e.departmentId) || null : null,
    managerId: e.managerId,
  }))
  const roots = nodes.filter((n) => !n.managerId)
  return ok({ roots, nodes, departments: depts, total: nodes.length })
})
