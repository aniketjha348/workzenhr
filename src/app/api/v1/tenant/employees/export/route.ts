import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route } from "@/lib/server/api"
import { toCsv } from "@/lib/server/csv"

// CSV export of the employee directory
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "employees:read")
  const tid = ctx.tenant.id
  const employees = await db.employee.findMany({
    where: { tenantId: tid, deletedAt: null },
    include: { department: { select: { name: true } }, designation: { select: { title: true } }, manager: { select: { firstName: true, lastName: true } } },
    orderBy: { employeeCode: "asc" },
  })

  const csv = toCsv(
    ["Employee Code", "First Name", "Last Name", "Email", "Phone", "Department", "Designation", "Manager", "Joining Date", "Status", "Type", "Location"],
    employees.map((e) => [
      e.employeeCode, e.firstName, e.lastName, e.email || "", e.phone || "",
      e.department?.name || "", e.designation?.title || "",
      e.manager ? `${e.manager.firstName} ${e.manager.lastName}` : "",
      e.joiningDate, e.employmentStatus, e.employmentType, e.workLocation || "",
    ]),
  )
  void ApiError
  return new Response(csv, {
    headers: {
      "Content-Type": "text/csv; charset=utf-8",
      "Content-Disposition": `attachment; filename="${ctx.tenant.slug}-employees.csv"`,
    },
  })
})
