import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, "apps/web", path), "utf8")

describe("ATT-SELFIE-01 selfie punch", () => {
  const checkin = read("src/app/api/v1/tenant/attendance/check-in/route.ts")

  test("punch accepts a size-capped JPEG/PNG data-URL selfie", () => {
    expect(checkin).toContain("SELFIE_MAX_BYTES = 400 * 1024")
    expect(checkin).toContain("data:image\\/(jpeg|png);base64")
    expect(checkin).toContain('"Selfie is too large (max 400 KB)"')
    expect(checkin).toContain('"INVALID_SELFIE"')
  })

  test("selfie is stored via document storage and linked to the record", () => {
    expect(checkin).toContain("putDocument")
    expect(checkin).toContain("attendance-selfies/")
    expect(checkin).toContain("selfiePath: selfiePath || null")
    expect(checkin).toContain("...(selfiePath ? { selfiePath } : {})")
  })

  test("a tenant that requires selfies rejects bare punches (fail closed)", () => {
    expect(checkin).toContain("requireSelfiePunch === true")
    expect(checkin).toContain('"SELFIE_REQUIRED"')
  })

  test("selfies are only visible to the employee and their managers", () => {
    const selfie = read("src/app/api/v1/tenant/attendance/selfie/route.ts")
    expect(selfie).toContain("canManageEmployee(ctx, employeeId)")
    expect(selfie).toContain("const isSelf = ctx.user.employeeId === employeeId")
    expect(selfie).toContain("getDocument")
  })

  test("schema + migration store the selfie path", () => {
    for (const schema of ["prisma/schema.prisma", "prisma/schema.postgres.prisma"]) {
      expect(read(schema)).toMatch(/selfiePath\s+String\?/)
    }
    const migration = read("prisma/migrations/10_attendance_selfie/migration.sql")
    expect(migration).toContain('ADD COLUMN "selfie_path"')
  })

  test("tenants can toggle the requirement in settings", () => {
    const settings = read("src/app/api/v1/tenant/settings/route.ts")
    expect(settings).toContain("requireSelfiePunch: z.boolean().optional()")
    const ui = read("src/components/hrms/tenant-org/settings.tsx")
    expect(ui).toContain("Require a selfie with every punch")
  })

  test("the ESS punch flow can attach a captured selfie", () => {
    const ess = read("src/components/hrms/tenant-app/ess-dashboard.tsx")
    expect(ess).toContain('capture="user"')
    expect(ess).toContain("readAsDataURL")
    expect(ess).toContain("selfieImage")
  })
})
