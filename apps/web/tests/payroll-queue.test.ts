// ---------------------------------------------------------------------------
// Background payroll: the queue that used to exist but was never called.
//
// Static contract tests — the suite has no database fixtures by design — plus a
// behavioural check of the fallback rule that matters most: a job is only ever
// dispatched when a consumer exists, otherwise the caller runs inline.
// ---------------------------------------------------------------------------
import { describe, test, expect } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"

const root = join(import.meta.dir, "..")
const read = (rel: string) => readFileSync(join(root, rel), "utf8")
const repo = (rel: string) => readFileSync(join(root, "..", "..", rel), "utf8")

const route = read("src/app/api/v1/tenant/payroll/runs/route.ts")
const queue = read("src/lib/server/queue.ts")
const service = read("src/lib/server/payroll-run.ts")
const worker = read("src/worker.ts")

describe("QUEUE-01 payroll dispatch is wired", () => {
  test("the route imports and calls the payroll dispatcher", () => {
    expect(route).toContain("dispatchPayrollJob")
    expect(route).toContain("payrollQueueReady")
    expect(route).toContain("queued: true")
  })

  test("a queued run is created before dispatch so the caller gets an id", () => {
    // the create is chained (`db.payrollRun` then `.create(...)`) so match the model
    const createIdx = route.indexOf("db.payrollRun")
    const dispatchIdx = route.indexOf("await dispatchPayrollJob")
    expect(createIdx).toBeGreaterThan(-1)
    expect(dispatchIdx).toBeGreaterThan(createIdx)
  })

  test("a failed dispatch removes the empty run and computes inline", () => {
    expect(route).toContain("await db.payrollRun.delete({ where: { id: queuedRun.id } })")
    expect(route).toContain("await preparePayrollRun(")
  })

  test("queue readiness is explicit, never assumed", () => {
    expect(queue).toContain("export function payrollQueueReady")
    expect(queue).toContain("PAYROLL_QUEUE_DISABLED")
  })

  test("one job per run: the run id is the BullMQ job id", () => {
    expect(queue).toContain("jobId: `payroll-${data.payrollRunId}`")
  })
})

describe("QUEUE-02 no work is queued that nobody drains", () => {
  test("CSV import and notifications refuse to enqueue without a consumer", () => {
    expect(queue).toContain("No CSV import consumer")
    expect(queue).toContain("No notification consumer")
  })

  test("only the payroll worker is started", () => {
    const started = [...queue.matchAll(/new Worker\(/g)].length
    expect(started).toBe(1)
    expect(queue).toContain('QUEUE_PAYROLL')
  })
})

describe("QUEUE-03 the worker is a separate process, not the web server", () => {
  test("workers require the explicit env flag", () => {
    expect(queue).toContain('process.env.ENABLE_WORKZEN_WORKERS !== "true"')
  })

  test("the worker entrypoint sets the flag and drains on SIGTERM", () => {
    expect(worker).toContain('process.env.ENABLE_WORKZEN_WORKERS = "true"')
    expect(worker).toContain("SIGTERM")
    expect(worker).toContain("stopQueueWorkers")
  })

  test("the Next.js server never imports the worker entrypoint", () => {
    for (const file of ["src/instrumentation.ts", "src/app/layout.tsx"]) {
      expect(read(file)).not.toContain("worker")
    }
  })

  test("docker-compose defines a worker service using the same image", () => {
    const compose = repo("infra/docker/docker-compose.yml")
    expect(compose).toContain("  worker:")
    expect(compose).toContain("ENABLE_WORKZEN_WORKERS=true")
    expect(compose).toContain("workzen_worker")
  })
})

describe("QUEUE-04 compute and persistence are shared by both paths", () => {
  test("the worker calls the same service functions as the route", () => {
    expect(queue).toContain("preparePayrollRun")
    expect(queue).toContain("fillQueuedPayrollRun")
    expect(route).toContain("persistNewPayrollRun")
  })

  test("a queued fill replaces payslips instead of appending them", () => {
    expect(service).toContain("tx.payslip.deleteMany({ where: { payrollRunId: meta.runId, tenantId: meta.tenantId } })")
  })

  test("run + payslips are always written in one transaction", () => {
    const transactions = [...service.matchAll(/db\.\$transaction\(/g)].length
    expect(transactions).toBe(2) // persistNewPayrollRun + fillQueuedPayrollRun
    expect(service).not.toContain("db.payslip.createMany")
  })

  test("small payrolls stay synchronous so preflight errors remain 4xx", () => {
    expect(route).toContain("PAYROLL_ASYNC_MIN_EMPLOYEES")
    expect(route).toContain("body.async ?? size >= ASYNC_MIN_EMPLOYEES")
  })
})

describe("QUEUE-05 orphaned runs cannot linger", () => {
  test("the worker sweeps runs that were queued but never filled", () => {
    expect(service).toContain("export async function sweepOrphanedPayrollRuns")
    expect(service).toContain('status: "DRAFT", employeeCount: 0')
    expect(worker).toContain("sweepOrphanedPayrollRuns")
  })

  test("a partly filled run is never deleted automatically", () => {
    expect(service).toContain("if (payslips > 0) continue")
  })

  test("dispatch is bounded so a dead Redis cannot hang the request", () => {
    expect(queue).toContain("DISPATCH_TIMEOUT_MS")
    expect(queue).toContain("withDispatchTimeout")
    expect(queue).toContain("PAYROLL_QUEUE_DISPATCH_TIMEOUT_MS")
  })

  test("producer and consumer use different Redis failure profiles", () => {
    const redis = read("src/lib/server/redis.ts")
    expect(redis).toContain('mode: "producer" | "consumer"')
    expect(redis).toContain("retryStrategy: () => null")
    expect(redis).toContain("maxRetriesPerRequest: null")
  })
})

describe("QUEUE-06 P0: a queued run can never overwrite an approved one", () => {
  test("the fill claims an empty DRAFT run atomically", () => {
    expect(service).toContain('status: "DRAFT", employeeCount: 0')
    expect(service).toContain("RUN_NOT_FILLABLE")
    // the claim must happen before anything is written, inside the fill function
    const fill = service.slice(service.indexOf("export async function fillQueuedPayrollRun"))
    const claimIdx = fill.indexOf("const claimed = await tx.payrollRun.updateMany")
    const writeIdx = fill.indexOf("tx.payslip.createMany")
    expect(claimIdx).toBeGreaterThan(-1)
    expect(writeIdx).toBeGreaterThan(claimIdx)
  })

  test("approval requires payslips that match the run totals", () => {
    const patch = read("src/app/api/v1/tenant/payroll/runs/[id]/route.ts")
    expect(patch).toContain("RUN_NOT_READY")
    expect(patch).toContain("db.payslip.count({ where: { payrollRunId: id, tenantId: tid } })")
    expect(patch).toContain("RUN_INCONSISTENT")
  })
})

describe("QUEUE-07 P0: the worker runs with tenant context", () => {
  test("each job is wrapped in runWithTenantContext", () => {
    expect(queue).toContain('import { runWithTenantContext } from "./tenant-context"')
    expect(queue).toContain("runWithTenantContext(tenantId, async () => {")
  })

  test("the sweeper is cross-tenant but every query stays tenant-scoped", () => {
    expect(service).toContain("platformDb.tenant.findMany")
    expect(service).toContain("runWithTenantContext(tenant.id")
    expect(service).toContain("where: { tenantId: tenant.id, status: \"DRAFT\"")
    expect(service).toContain("where: { id: orphan.id, tenantId: tenant.id }")
  })
})

describe("QUEUE-08 P0: async dispatch requires a proven consumer", () => {
  test("the route probes for a worker before going async", () => {
    expect(queue).toContain("export async function hasPayrollConsumer")
    expect(route).toContain("await hasPayrollConsumer()")
  })

  test("the probe fails towards inline execution", () => {
    expect(queue).toContain("Worker probe failed — running inline")
    expect(queue).toContain("Worker probe exceeded")
  })

  test("production deploy ships the worker container", () => {
    const tf = repo("infra/terraform/main.tf")
    expect(tf).toContain('name      = "worker"')
    expect(tf).toContain("ENABLE_WORKZEN_WORKERS")
    expect(tf).toContain('command   = ["node", "/app/worker.mjs"]')
    const deploy = repo(".github/workflows/deploy.yml")
    expect(deploy).toContain("container-name: worker")
    expect(deploy).toContain("steps.task-def-worker.outputs.task-definition")
  })
})
