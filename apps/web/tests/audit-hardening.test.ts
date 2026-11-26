// ---------------------------------------------------------------------------
// Regression tests for the audit batch that followed the Postgres verification:
// platform read gates, the OTP tenant-binding rule, and the two payroll guards
// that stop money from being invented or silently zeroed.
// ---------------------------------------------------------------------------
import { describe, test, expect } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import { canOpenPlatformPage, PLATFORM_ADMIN_ROLES, PLATFORM_FINANCE_ROLES } from "@/lib/platform-roles"

const root = join(import.meta.dir, "..")
const read = (rel: string) => readFileSync(join(root, rel), "utf8")

describe("PLATFORM-01 reads follow the role matrix", () => {
  test("money surfaces are finance-only", () => {
    for (const file of [
      "src/app/api/v1/platform/overview/route.ts",
      "src/app/api/v1/platform/payments/route.ts",
      "src/app/api/v1/platform/subscriptions/route.ts",
    ]) {
      expect(read(file)).toContain("PLATFORM_FINANCE_ROLES")
    }
    expect(PLATFORM_FINANCE_ROLES).toContain("FINANCE")
    expect(PLATFORM_FINANCE_ROLES).not.toContain("SUPPORT")
  })

  test("staff directory and global settings are super-admin only", () => {
    for (const file of [
      "src/app/api/v1/platform/users/route.ts",
      "src/app/api/v1/platform/settings/route.ts",
    ]) {
      expect(read(file)).toContain("PLATFORM_ADMIN_ROLES")
    }
    expect(PLATFORM_ADMIN_ROLES).toEqual(["SUPER_ADMIN"])
  })

  test("the console hides what a role cannot read", () => {
    // SUPPORT: customers, leads, audit, monitoring — never money or staff
    expect(canOpenPlatformPage("SUPPORT", "tenants")).toBe(true)
    expect(canOpenPlatformPage("SUPPORT", "leads")).toBe(true)
    expect(canOpenPlatformPage("SUPPORT", "audit")).toBe(true)
    expect(canOpenPlatformPage("SUPPORT", "payments")).toBe(false)
    expect(canOpenPlatformPage("SUPPORT", "dashboard")).toBe(false)
    expect(canOpenPlatformPage("SUPPORT", "users")).toBe(false)
    expect(canOpenPlatformPage("SUPPORT", "settings")).toBe(false)
    // FINANCE: money yes, staff no
    expect(canOpenPlatformPage("FINANCE", "payments")).toBe(true)
    expect(canOpenPlatformPage("FINANCE", "users")).toBe(false)
    // SUPER_ADMIN: everything
    expect(canOpenPlatformPage("SUPER_ADMIN", "users")).toBe(true)
    expect(canOpenPlatformPage("SUPER_ADMIN", "settings")).toBe(true)
    // unknown page keys stay open (new sections are additive)
    expect(canOpenPlatformPage("SUPPORT", "some-new-page")).toBe(true)
    expect(canOpenPlatformPage(null, "tenants")).toBe(false)
  })

  test("the sidebar and the page guard use the same matrix", () => {
    const app = read("src/components/hrms/platform-app.tsx")
    // sidebar filters by role
    expect(app).toContain("canOpenPlatformPage(role, item.key)")
    // the rendered page is derived from the same matrix (no state write in an effect)
    expect(app).toContain("canOpenPlatformPage(role, requestedKey)")
    expect(app).toContain("const pageKey = allowedKey")
  })
})

describe("PLATFORM-02 OTP login must not guess the workspace", () => {
  test("the lookup no longer scans every tenant", () => {
    const lookup = read("src/lib/server/otp/lookup.ts")
    expect(lookup).not.toContain("tenant: { status: \"ACTIVE\" }")
    expect(lookup).not.toContain("where: { phone: { not: null }, deletedAt: null, tenant:")
    expect(lookup).toContain("Callers must name the workspace")
  })

  test("both OTP endpoints answer WORKSPACE_REQUIRED without a tenant context", () => {
    for (const file of [
      "src/app/api/v1/auth/otp/send/route.ts",
      "src/app/api/v1/auth/otp/verify/route.ts",
    ]) {
      expect(read(file)).toContain("WORKSPACE_REQUIRED")
    }
  })

  test("password login keeps the same rule (no tenant scan)", () => {
    expect(read("src/lib/server/auth.ts")).toContain("refuse rather than scanning every tenant")
  })
})

describe("PAYROLL-01 statutory rules are never invented", () => {
  test("an empty rule set blocks the run with RULES_MISSING", () => {
    const run = read("src/lib/server/payroll-run.ts")
    expect(run).toContain('"RULES_MISSING"')
    expect(run).toContain("No statutory payroll rules are in force for")
  })

  test("partial configuration is reported, not swallowed", () => {
    const run = read("src/lib/server/payroll-run.ts")
    expect(run).toContain('const MISSING_RULE_WARNINGS = ["EPF", "ESI", "PT", "TDS"]')
    expect(run).toContain("missingRuleKeys: MISSING_RULE_WARNINGS")
    expect(read("src/app/api/v1/tenant/payroll/runs/route.ts")).toContain("missingRuleKeys")
  })
})

describe("PAYROLL-02 corrupt YTD data blocks the run", () => {
  test("prior payslip JSON is parsed strictly and failures are listed", () => {
    const run = read("src/lib/server/payroll-run.ts")
    expect(run).toContain("readBreakupSafe")
    expect(run).toContain('"CORRUPT_PRIOR_PAYSLIP"')
    expect(run).toContain("YTD TDS/PT cannot be trusted")
    // the old silent-zero shape must be gone
    expect(run).not.toContain("const breakup = readBreakup(payslip.taxBreakup)")
  })

  test("the YTD query carries the employee code for the message", () => {
    expect(read("src/lib/server/payroll-run.ts")).toContain("employee: { select: { employeeCode: true } }")
  })
})

describe("DEPLOY-01 deployment wiring keeps the two database roles apart", () => {
  const repo = join(root, "..", "..")
  const readRepo = (rel: string) => readFileSync(join(repo, rel), "utf8")

  test("docker compose: tenant plane uses the app role, platform + migrate use the owner", () => {
    const compose = readRepo("infra/docker/docker-compose.yml")
    // tenant plane (web + worker)
    expect(compose.split("DATABASE_URL=postgresql://${APP_DB_USER").length - 1).toBe(2)
    // the only owner-role DATABASE_URL left is the migrate service (DDL)
    expect(compose.split("\n      - DATABASE_URL=postgresql://${POSTGRES_USER").length - 1).toBe(1)
    // platform plane keeps the owner role (2 services) and migrations do too
    expect(compose.split("PLATFORM_DATABASE_URL=postgresql://${POSTGRES_USER").length - 1).toBe(2)
    expect(compose).toContain("      - DATABASE_URL=postgresql://${POSTGRES_USER")
    // the app role is created on first boot
    expect(compose).toContain("./init:/docker-entrypoint-initdb.d:ro")
  })

  test("the init script creates a non-superuser, non-bypass role", () => {
    const init = readRepo("infra/docker/init/10-rls-app-role.sh")
    expect(init).toContain("NOSUPERUSER NOBYPASSRLS")
    expect(init).toContain("ALTER DEFAULT PRIVILEGES FOR ROLE")
    expect(init).toContain("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES")
  })

  test("terraform warns when both planes share one secret", () => {
    const main = readRepo("infra/terraform/main.tf")
    expect(main).toContain('check "rls_planes_use_separate_roles"')
    expect(main).toContain("var.database_url_secret_arn != var.platform_database_url_secret_arn")
  })

  test("the split is documented for both deployments", () => {
    const doc = readRepo("doc/POSTGRES_RLS.md")
    expect(doc).toContain("APP_DB_USER")
    expect(doc).toContain("database_url_secret_arn")
    expect(doc).toContain("MIGRATION_DATABASE_URL_SECRET_ARN")
  })
})
