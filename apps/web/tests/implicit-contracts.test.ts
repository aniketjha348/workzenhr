// ---------------------------------------------------------------------------
// Implicit-contract tests.
//
// Each test locks down one of the implicit behaviours found in the audit so it
// cannot silently regress: isolation allowlists, schema parity, module gating,
// date sources, JSON parsing, CSV serialisation, role duplication and the
// "backend down vs. logged out" distinction.
// ---------------------------------------------------------------------------
import { describe, test, expect } from "bun:test"
import { readFileSync, readdirSync, statSync } from "node:fs"
import { join } from "node:path"
import { tenantOwnedModels } from "@/lib/db"
import { PERM_MODULE_KEYS } from "@/lib/plans"
import { PERMISSIONS } from "@/lib/rbac"
import { computePayslip } from "@/lib/payroll-engine"
import { SCHEMA_DEFAULT_PARITY } from "@/lib/defaults"

const root = join(import.meta.dir, "..")
const read = (rel: string) => readFileSync(join(root, rel), "utf8")

function walk(dir: string, out: string[] = []): string[] {
  for (const entry of readdirSync(dir)) {
    const full = join(dir, entry)
    if (statSync(full).isDirectory()) walk(full, out)
    else if (entry.endsWith(".ts") || entry.endsWith(".tsx")) out.push(full)
  }
  return out
}

const apiFiles = walk(join(root, "src/app/api"))

describe("IMPLICIT-01 tenant isolation allowlist is complete", () => {
  test("every model with a tenantId field is guarded, except the platform billing pair", () => {
    const schema = read("prisma/schema.prisma")
    const models = [...schema.matchAll(/model\s+(\w+)\s*\{([\s\S]*?)\n\}/g)]
    const withTenant = models.filter(([, , body]) => /^\s*tenantId\s+/m.test(body)).map(([, name]) => name)
    expect(withTenant.length).toBeGreaterThan(10)

    // Deliberate exceptions: platform-database entities (billing + pre-auth OTP).
    const exempt = new Set(["Subscription", "Payment", "PaymentOrder", "OtpCode"])
    const guarded = new Set(tenantOwnedModels())
    const missing = withTenant.filter((name) => !exempt.has(name) && !guarded.has(name))
    expect(missing).toEqual([])
  })

  test("AttendanceCorrection is guarded (was the gap the audit found)", () => {
    expect(tenantOwnedModels()).toContain("AttendanceCorrection")
  })
})

describe("IMPLICIT-02 dev and production schemas stay in parity", () => {
  const dev = read("prisma/schema.prisma")
  const prod = read("prisma/schema.postgres.prisma")
  const modelsOf = (src: string) =>
    new Map([...src.matchAll(/model\s+(\w+)\s*\{([\s\S]*?)\n\}/g)].map(([, n, body]) => [n, body]))
  const fieldsOf = (body: string) =>
    [...body.matchAll(/^\s{2,}(\w+)\s+\S+/gm)].map(([, f]) => f).filter((f) => !f.startsWith("@@"))

  const devModels = modelsOf(dev)
  const prodModels = modelsOf(prod)

  test("every dev model exists in the production schema", () => {
    const missing = [...devModels.keys()].filter((name) => !prodModels.has(name))
    expect(missing).toEqual([])
  })

  test("model + field names match in BOTH directions", () => {
    const problems: string[] = []
    for (const name of prodModels.keys()) if (!devModels.has(name)) problems.push(`${name} (prod only)`)
    for (const [name, body] of devModels) {
      const prodBody = prodModels.get(name)
      if (!prodBody) continue
      const prodFields = new Set(fieldsOf(prodBody))
      const devFields = new Set(fieldsOf(body))
      for (const field of devFields) if (!prodFields.has(field)) problems.push(`${name}.${field} (missing in prod)`)
      for (const field of prodFields) if (!devFields.has(field)) problems.push(`${name}.${field} (prod only)`)
    }
    expect(problems).toEqual([])
  })

  test("types agree, with the documented String↔enum exception", () => {
    // SQLite has no enums: dev stores enum-like columns as String and prod
    // uses a real enum. Any OTHER type divergence is a production-only bug.
    const typesOf = (body: string) => {
      const map = new Map<string, string>()
      for (const line of body.split("\n")) {
        const m = line.match(/^\s{2,}(\w+)\s+(\w+)/)
        if (m) map.set(m[1], m[2])
      }
      return map
    }
    const enumNames = new Set([...prod.matchAll(/enum\s+(\w+)\s*\{/g)].map(([, n]) => n))
    const problems: string[] = []
    for (const [name, body] of devModels) {
      const prodBody = prodModels.get(name)
      if (!prodBody) continue
      const devTypes = typesOf(body)
      const prodTypes = typesOf(prodBody)
      for (const [field, devType] of devTypes) {
        const prodType = prodTypes.get(field)
        if (!prodType || devType === prodType) continue
        const enumException = devType === "String" && enumNames.has(prodType)
        if (!enumException) problems.push(`${name}.${field}: ${devType} vs ${prodType}`)
      }
    }
    expect(problems).toEqual([])
  })
})

describe("IMPLICIT-03 module gating cannot fail open", () => {
  test("every gated permission maps to a real module key", () => {
    expect(PERM_MODULE_KEYS.length).toBeGreaterThan(0)
    for (const key of PERM_MODULE_KEYS) expect(key).toMatch(/:read$|:manage$|:approve$/)
  })

  test("every permission owned by a sold module is gated", () => {
    // A permission for a module that is sold separately MUST appear in the
    // billing gate, otherwise the feature ships to every plan that has the
    // permission in its role matrix (fail-open).
    const soldModulePrefixes = ["payroll", "recruitment", "performance", "reports", "audit"]
    // Documented exception: payroll:self:read stays ungated so an employee can
    // always read their own payslips in ESS, whatever plan the tenant is on.
    // Org-wide payroll:read IS gated (it is the paid payroll module).
    const documentedExceptions = ["payroll:self:read"]
    const shouldBeGated = PERMISSIONS.filter(
      (perm) => soldModulePrefixes.includes(perm.split(":")[0]) && !documentedExceptions.includes(perm),
    )
    const ungated = shouldBeGated.filter((perm) => !PERM_MODULE_KEYS.includes(perm))
    expect(ungated).toEqual([])
  })

  test("the gate map never references a permission that does not exist", () => {
    const unknown = PERM_MODULE_KEYS.filter((key) => !PERMISSIONS.includes(key as (typeof PERMISSIONS)[number]))
    expect(unknown).toEqual([])
  })
})

describe("IMPLICIT-04 no unguarded JSON.parse in API routes", () => {
  test("routes use readJson/readJsonArray/parseJsonStrict instead of JSON.parse", () => {
    const offenders = apiFiles.filter((file) => readFileSync(file, "utf8").includes("JSON.parse("))
    expect(offenders.map((f) => f.replace(root, ""))).toEqual([])
  })
})

describe("IMPLICIT-05 business dates come from the tenant timezone", () => {
  test("no tenant route derives 'today' from the server UTC clock", () => {
    const offenders = apiFiles.filter((file) => /new Date\(\)\.toISOString\(\)\.slice\(0, 10\)/.test(readFileSync(file, "utf8")))
    expect(offenders.map((f) => f.replace(root, ""))).toEqual([])
  })
})

describe("IMPLICIT-06 one CSV serializer owns escaping", () => {
  test("no route declares a local csv() helper", () => {
    const offenders = apiFiles.filter((file) => /function csv\(/.test(readFileSync(file, "utf8")))
    expect(offenders.map((f) => f.replace(root, ""))).toEqual([])
  })

  test("statutory export uses the shared serializer", () => {
    const src = read("src/app/api/v1/tenant/payroll/runs/[id]/export/route.ts")
    expect(src).toContain("toCsvRows")
    expect(src).toContain("@/lib/server/csv")
  })
})

describe("IMPLICIT-07 employee scope is consumed through the helper", () => {
  test("no route builds an employeeId 'in' clause from a raw scope", () => {
    const offenders = apiFiles.filter((file) => /scope \? \{ employeeId: \{ in: scope \} \} : \{\}/.test(readFileSync(file, "utf8")))
    expect(offenders.map((f) => f.replace(root, ""))).toEqual([])
  })

  test("the helper documents the null-means-all contract", () => {
    const src = read("src/lib/server/authorization.ts")
    expect(src).toContain("export function employeeScopeWhere")
    expect(src).toContain("export function scopeAllows")
  })
})

describe("IMPLICIT-08 roles are not re-declared per route", () => {
  test("no file declares a literal role gate (permission or role-set)", () => {
    // Notification *targeting* lists and the role vocabulary enum are not
    // permission gates, so they are allowed by shape, not by filename.
    const allowed = [
      /toRoles: \[/,                                        // who receives a notification
      /role: z\.enum\(\[/,                                  // validation vocabulary
    ]
    const files = [...apiFiles, ...walk(join(root, "src/lib"))]
    const offenders: string[] = []
    for (const file of files) {
      if (file.endsWith("/lib/roles.ts") || file.endsWith("/lib/rbac.ts")) continue
      const src = readFileSync(file, "utf8")
      for (const line of src.split("\n")) {
        if (allowed.some((re) => re.test(line))) continue
        const literalRoleArray = /\[\s*"OWNER"/.test(line)
        const roleSetConstructor = /new Set\(\[.*"OWNER"/.test(line)
        if (literalRoleArray || roleSetConstructor) offenders.push(file.replace(root, "") + ": " + line.trim().slice(0, 70))
      }
    }
    expect(offenders).toEqual([])
  })

  test("role sets live in one module", () => {
    const roles = read("src/lib/roles.ts")
    for (const name of ["HR_ROLES", "ORG_ATTENDANCE_ROLES", "PAYROLL_STAFF_ROLES", "LEAVE_ADMIN_ROLES"]) {
      expect(roles).toContain(`export const ${name}`)
    }
  })
})

describe("IMPLICIT-09 auth outages are not reported as logged-out", () => {
  test("getAuth distinguishes backend failure from an absent session", () => {
    expect(read("src/lib/server/auth.ts")).toContain("export class AuthBackendError")
    expect(read("src/lib/server/api.ts")).toContain("AUTH_BACKEND_UNAVAILABLE")
  })

  test("the request cache re-throws backend failures instead of caching null", () => {
    expect(read("src/lib/server/api.ts")).toContain("if (error instanceof AuthBackendError) throw error")
  })
})

describe("IMPLICIT-10 dangerous production toggles are refused at boot", () => {
  test("instrumentation rejects the virtual-host header in production", () => {
    expect(read("src/instrumentation.ts")).toContain("ALLOW_VIRTUAL_HOST_HEADER")
  })

  test("CSRF reliance on SameSite is documented where the check lives", () => {
    const src = read("src/lib/server/api.ts")
    expect(src).toContain("SameSite=lax")
    expect(src).not.toContain('sameSite: "none"')
  })
})

describe("IMPLICIT-11 apex login never guesses a workspace", () => {
  test("an unresolved apex login asks for the workspace explicitly", () => {
    const src = read("src/app/api/v1/auth/login/route.ts")
    expect(src).toContain("WORKSPACE_REQUIRED")
    expect(read("src/lib/server/auth.ts")).toContain("No workspace context: refuse")
  })
})

describe("IMPLICIT-12 payslip allowances are tenant configuration", () => {
  test("the engine reads allowances from input with documented fallbacks", () => {
    const src = read("src/lib/payroll-engine/engine.ts")
    expect(src).toContain("input.allowances?.conveyance")
    expect(src).toContain("input.allowances?.medical")
  })

  test("the run route feeds tenant settings into the engine", () => {
    const src = read("src/lib/server/payroll-run.ts")
    expect(src).toContain("payslipAllowances")
    expect(src).toContain("allowances: payslipAllowances")
  })

  test("custom allowances change the computed earnings", () => {
    const base = computePayslip(
      { grossMonthly: 50000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-10" },
      {},
    )
    const custom = computePayslip(
      {
        grossMonthly: 50000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-10",
        allowances: { conveyance: 3000, medical: 2000 },
      },
      {},
    )
    const pick = (r: typeof base, name: string) => r.earnings.find((line) => line.name.includes(name))?.amount
    expect(pick(base, "Conveyance")).toBe(1600)
    expect(pick(base, "Medical")).toBe(1250)
    expect(pick(custom, "Conveyance")).toBe(3000)
    expect(pick(custom, "Medical")).toBe(2000)
    // Gross must still balance exactly.
    expect(custom.earnings.reduce((sum, line) => sum + line.amount, 0)).toBe(custom.gross)
  })
})

describe("IMPLICIT-13 platform plans advertise catalog ownership", () => {
  test("the plans API reports catalogManaged and the dialog explains it", () => {
    expect(read("src/app/api/v1/platform/plans/route.ts")).toContain("catalogManaged")
    expect(read("src/components/hrms/platform-billing/plan-dialog.tsx")).toContain("catalog-managed")
  })
})

describe("IMPLICIT-14 layered defaults agree with each other", () => {
  test("prisma defaults match the shared constants", () => {
    const schema = read("prisma/schema.prisma")
    for (const [field, value] of Object.entries(SCHEMA_DEFAULT_PARITY)) {
      const line = schema.split("\n").find((l) => l.trimStart().startsWith(field + " "))
      expect(line).toBeDefined()
      expect(line).toContain('@default("' + value + '")')
    }
  })

  test("statutory defaults live in exactly one layer (the Prisma schema)", () => {
    // A Zod default + a Prisma default means changing one silently changes
    // payroll tax while the other keeps the old value. The route must let the
    // schema decide, so these fields stay optional in the input contract.
    const src = read("src/app/api/v1/tenant/employees/route.ts")
    expect(src).toContain("taxRegime: z.enum([\"NEW\", \"OLD\"]).optional()")
    expect(src).not.toContain(".default(DEFAULT_TAX_REGIME)")
    expect(src).not.toContain('.default("NEW")')
    expect(src).toContain("employmentStatus: z.enum(")
    expect(src).not.toContain(".default(DEFAULT_EMPLOYMENT_STATUS)")
  })
})

describe("IMPLICIT-15 the response contract is documented where it bites", () => {
  test("ok() warns that payloads must be masked explicitly", () => {
    expect(read("src/lib/server/api.ts")).toContain("EXPLICIT CONTRACT")
  })

  test("employee payloads mask tax declarations for non-payroll roles", () => {
    expect(read("src/app/api/v1/tenant/employees/route.ts")).toContain("tdsDeclarations: sensitive ?")
    expect(read("src/app/api/v1/tenant/employees/[id]/route.ts")).toContain("tdsDeclarations: sensitive ?")
  })
})

describe("IMPLICIT-16 the schema documents its own conventions", () => {
  test("money, date and JSON conventions are stated in the schema", () => {
    const schema = read("prisma/schema.prisma")
    expect(schema).toContain("IMPLICIT CONVENTIONS")
    expect(schema).toContain("whole rupees")
    expect(schema).toContain("lib/server/json.ts")
  })
})

describe("IMPLICIT-17 the seed cannot destroy data without consent", () => {
  test("ALLOW_SEED is required in every environment", () => {
    const src = read("prisma/seed.ts")
    expect(src).toContain('process.env.ALLOW_SEED !== "true"')
    expect(src).not.toContain('process.env.NODE_ENV === "production" && process.env.ALLOW_SEED')
  })
})
