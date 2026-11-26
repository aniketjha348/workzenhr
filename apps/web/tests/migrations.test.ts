import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, path), "utf8")

describe("database migration safety", () => {
  test("runtime startup never mutates schema", () => {
    const entrypoint = read("infra/docker/entrypoint.sh")
    expect(entrypoint).not.toContain("db push")
    expect(entrypoint).not.toContain("accept-data-loss")
    expect(entrypoint).toContain("migrate deploy")
  })

  test("versioned migrations include constraints and RLS", () => {
    const hardening = read("apps/web/prisma/migrations/1_hardening_rls/migration.sql")
    expect(hardening).toContain("FORCE ROW LEVEL SECURITY")
    expect(hardening).toContain("current_setting('app.tenant_id'")
    expect(hardening).toContain("salary_structure_one_active")
    expect(hardening).toContain("payslip_values_non_negative")
    expect(hardening).toContain("DISABLE ROW LEVEL SECURITY")
    expect(hardening).toContain("REVOKE ALL ON TABLE %I FROM workzenhr_app")
    expect(hardening).toContain("GRANT SELECT ON TABLE plan TO workzenhr_app")
    const orders = read("apps/web/prisma/migrations/2_payment_orders/migration.sql")
    expect(orders).toContain('CREATE TABLE "payment_order"')
    expect(orders).toContain("ENABLE ROW LEVEL SECURITY")
    expect(orders).toContain('GRANT SELECT, INSERT, UPDATE, DELETE ON "payment_order" TO workzenhr_platform')
    const paymentOrderId = read("apps/web/prisma/migrations/3_payment_order_id/migration.sql")
    expect(paymentOrderId).toContain('CREATE UNIQUE INDEX "payment_provider_order_id_key"')
  })

  test("production schema makes payment references and provider orders unique", () => {
    const schema = read("apps/web/prisma/schema.postgres.prisma")
    expect(schema).toMatch(/reference\s+String\?\s+@unique/)
    expect(schema).toMatch(/providerOrderId\s+String\?\s+@unique/)
  })

  test("production entrypoint uses the standalone server copied to the image root", () => {
    expect(read("infra/docker/entrypoint.sh")).toContain("exec node server.js")
    expect(read("apps/web/package.json")).toContain("node .next/standalone/apps/web/server.js")
  })
})

describe("deployment safety", () => {
  test("Next.js type errors are not suppressed and runtime config is validated", () => {
    expect(read("apps/web/next.config.ts")).toContain("ignoreBuildErrors: false")
    expect(read("apps/web/src/instrumentation.ts")).toContain("REDIS_URL")
    expect(read("apps/web/src/instrumentation.ts")).toContain("SESSION_SECRET")
    expect(read("apps/web/src/instrumentation.ts")).toContain("RAZORPAY_WEBHOOK_SECRET")
  })

  test("Compose runs a one-shot migration before the web service", () => {
    const compose = read("infra/docker/docker-compose.yml")
    expect(compose).toContain("migrate:")
    expect(compose).toContain("service_completed_successfully")
  })

  test("workflow uses protected production, working AWS auth, pinned actions, migrations, and smoke tests", () => {
    const workflow = read(".github/workflows/deploy.yml")
    expect(workflow).toContain("environment: production")
    // OIDC is intentionally disabled until the IAM trust policy authorizes GitHub.
    expect(workflow).not.toContain("id-token: write")
    expect(workflow).not.toContain("role-to-assume:")
    expect(workflow).toContain("aws-access-key-id: ${{ secrets.AWS_ACCESS_KEY_ID }}")
    expect(workflow).toContain("aws-secret-access-key: ${{ secrets.AWS_SECRET_ACCESS_KEY }}")
    const renderedEnvironment = workflow.split("environment-variables: |")[1]?.split("secrets: |")[0] || ""
    expect(renderedEnvironment).not.toContain("PLATFORM_DATABASE_URL")
    expect(workflow).toContain("PLATFORM_DATABASE_URL=${{ vars.PLATFORM_DATABASE_URL_SECRET_ARN }}")
    expect(workflow).toContain("MIGRATION_DATABASE_URL_SECRET_ARN")
    expect(workflow).toContain("REDIS_URL=${{ vars.REDIS_URL }}")
    expect(workflow).toContain("prisma migrate deploy")
    expect(workflow).toContain("P3008")
    expect(workflow).toContain("Production smoke test")
    expect(workflow).toContain("TASK_DEFINITION_PATH: ${{ steps.task-def.outputs.task-definition }}")
    expect(workflow).toContain('fs.readFileSync(process.env.TASK_DEFINITION_PATH, "utf8")')
    expect(workflow).toContain('const secretNames = new Set')
    expect(workflow).toContain("Remove duplicate env vars from rendered task definition")
    expect(workflow).toContain("RAZORPAY_MOCK cannot be enabled in production")
    expect(workflow).toContain("OTP_DEMO_MODE cannot be enabled in production")
    expect(workflow).toMatch(/setup-bun@[0-9a-f]{40}/)
    expect(workflow).toMatch(/build-push-action@[0-9a-f]{40}/)
  })
})
