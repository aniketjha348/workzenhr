import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, "apps/web", path), "utf8")

describe("ATT-SHIFT-01 employee shift assignment", () => {
  test("punch math uses the employee's assigned shift with a first-shift fallback", () => {
    const checkin = read("src/app/api/v1/tenant/attendance/check-in/route.ts")
    expect(checkin).toContain("include: { tenant: { select: { timezone: true } }, shift: true }")
    expect(checkin).toContain("employee.shift || (await db.shift.findFirst")
    expect(checkin).toContain("orderBy: { createdAt: \"asc\" }")
  })

  test("employee create/patch accept a tenant-validated shiftId", () => {
    const create = read("src/app/api/v1/tenant/employees/route.ts")
    const patch = read("src/app/api/v1/tenant/employees/[id]/route.ts")
    expect(create).toContain("shiftId: z.string().optional().nullable()")
    expect(create).toContain("shiftId: body.shiftId || null")
    expect(patch).toContain('["shiftId", db.shift]')
    const schema = read("prisma/schema.prisma")
    expect(schema).toMatch(/model Employee[\s\S]*?shiftId\s+String\?/)
  })
})

describe("ATT-CORR-01 attendance correction workflow", () => {
  const list = read("src/app/api/v1/tenant/attendance/corrections/route.ts")
  const decide = read("src/app/api/v1/tenant/attendance/corrections/[id]/route.ts")

  test("employees file corrections for themselves only, one pending per date", () => {
    expect(list).toContain("ctx.user.employeeId")
    expect(list).toContain("CORRECTION_PENDING")
    expect(list).toContain("employeeScope(ctx, ORG_ATTENDANCE_ROLES)")
  })

  test("decisions are restricted to the employee's managers/HR (canManageEmployee)", () => {
    expect(decide).toContain("canManageEmployee(ctx, correction.employeeId)")
    expect(decide).toContain('requireTenant(req, "attendance:write")')
    expect(decide).toContain("already ${correction.status.toLowerCase()}")
  })

  test("approval applies the fix to the attendance record with the approver's name", () => {
    expect(decide).toContain("correctedBy: ctx.user.email")
    expect(decide).toContain("lopDays")
    expect(decide).toContain("attendanceCorrection.update")
    expect(decide).toContain("attendanceRecord.update")
    expect(decide).toContain("attendanceRecord.create")
  })

  test("rejection notifies the requester without touching attendance", () => {
    const start = decide.indexOf('body.action === "reject"')
    const end = decide.indexOf("// Approve → apply")
    const rejectBlock = decide.slice(start, end)
    expect(rejectBlock).toContain("attendance.correction_rejected")
    expect(rejectBlock).toContain("notifyTenantUsers")
    expect(rejectBlock.includes("attendanceRecord.update")).toBe(false)
  })

  test("the new table is tenant-isolated in the migration (RLS + grants)", () => {
    const migration = read("prisma/migrations/9_shift_assignment_corrections/migration.sql")
    expect(migration).toContain('CREATE TABLE "attendance_correction"')
    expect(migration).toContain("ENABLE ROW LEVEL SECURITY")
    expect(migration).toContain("current_setting('app.tenant_id', true)")
    expect(migration).toContain('GRANT SELECT, INSERT, UPDATE, DELETE ON "attendance_correction" TO workzenhr_app')
    expect(migration).toContain('"shift_id"')
  })

  test("both schemas declare the correction model", () => {
    for (const schema of ["prisma/schema.prisma", "prisma/schema.postgres.prisma"]) {
      const src = read(schema)
      expect(src).toContain("model AttendanceCorrection")
    }
  })
})
