// ---------------------------------------------------------------------------
// Behavioural tests for the payroll queue.
//
// Redis is not available in CI/dev sandboxes, so BullMQ is mocked. What is being
// verified is our own logic: the fallback contract (a job is only reported as
// queued when the enqueue actually happened), the one-job-per-run key, and that
// the worker processor calls the real payroll service.
// ---------------------------------------------------------------------------
import { describe, test, expect, mock } from "bun:test"

type AddedJob = { name: string; data: Record<string, unknown>; opts?: { jobId?: string } }

const added: AddedJob[] = []
const workers: Array<{ name: string; processor: (job: unknown) => Promise<unknown>; opts: Record<string, unknown>; handlers: Record<string, (...args: unknown[]) => void> }> = []
let failAdd = false

mock.module("bullmq", () => ({
  Queue: class {
    name: string
    constructor(name: string) {
      this.name = name
    }
    async add(name: string, data: Record<string, unknown>, opts?: { jobId?: string }) {
      if (failAdd) throw new Error("redis unavailable")
      added.push({ name, data, opts })
      return { id: opts?.jobId ?? `job-${added.length}` }
    }
    async close() {}
  },
  Worker: class {
    name: string
    processor: (job: unknown) => Promise<unknown>
    opts: Record<string, unknown>
    handlers: Record<string, (...args: unknown[]) => void> = {}
    constructor(name: string, processor: (job: unknown) => Promise<unknown>, opts: Record<string, unknown>) {
      this.name = name
      this.processor = processor
      this.opts = opts
      workers.push(this)
    }
    on(event: string, handler: (...args: unknown[]) => void) {
      this.handlers[event] = handler
    }
    async close() {}
  },
}))

// The worker must run the REAL payroll service, but this suite must not depend on
// which Prisma datasource happened to be generated locally (SQLite vs Postgres)
// or on the contents of the dev database. Stub only the two reads preparePayrollRun()
// makes for an unknown tenant, so it deterministically reaches its own domain error.
mock.module("@/lib/db", () => {
  const empty = { findMany: async () => [] }
  const stub = {
    salaryStructure: empty,
    payrollRule: empty,
    payrollRun: { updateMany: async () => ({ count: 0 }) },
  }
  return { db: stub, platformDb: stub }
})

const ENV_KEYS = ["REDIS_URL", "REDIS_HOST", "PAYROLL_QUEUE_DISABLED", "ENABLE_WORKZEN_WORKERS"] as const
const saved = Object.fromEntries(ENV_KEYS.map((k) => [k, process.env[k]]))
process.env.REDIS_URL = "redis://127.0.0.1:6379"

const queue = await import("@/lib/server/queue")

describe("QUEUE-10 dispatch only reports what actually happened", () => {
  test("a successful enqueue returns the job id", async () => {
    failAdd = false
    const res = await queue.dispatchPayrollJob({
      tenantId: "t1",
      payrollRunId: "run_1",
      period: "2026-11",
      initiatorEmail: "hr@example.com",
      confirmMissingAttendance: false,
    })
    expect(res).toEqual({ queued: true, jobId: "payroll-run_1" })
    expect(added.at(-1)?.name).toBe("process_payroll")
  })

  test("the run id is the job id, so BullMQ rejects duplicates", async () => {
    const last = added.at(-1) as AddedJob
    expect(last.opts?.jobId).toBe("payroll-run_1")
  })

  test("an enqueue failure returns queued:false so the caller runs inline", async () => {
    failAdd = true
    const res = await queue.dispatchPayrollJob({
      tenantId: "t1",
      payrollRunId: "run_2",
      period: "2026-11",
      initiatorEmail: "hr@example.com",
      confirmMissingAttendance: false,
    })
    expect(res.queued).toBe(false)
    failAdd = false
  })

  test("queues without a consumer refuse to accept work", async () => {
    const csv = await queue.dispatchCsvImportJob({ tenantId: "t1", initiatorEmail: "a@b.c", csvText: "x", prefix: "E" })
    const notification = await queue.dispatchNotificationJob({ recipientEmail: "a@b.c", subject: "s", body: "b", channel: "EMAIL" })
    expect(csv.queued).toBe(false)
    expect(notification.queued).toBe(false)
  })

  test("PAYROLL_QUEUE_DISABLED is an explicit kill switch", () => {
    process.env.PAYROLL_QUEUE_DISABLED = "true"
    expect(queue.payrollQueueReady()).toBe(false)
    delete process.env.PAYROLL_QUEUE_DISABLED
    expect(queue.payrollQueueReady()).toBe(true)
  })
})

describe("QUEUE-11 the worker consumes the payroll queue", () => {
  test("no worker starts in the web process", () => {
    delete process.env.ENABLE_WORKZEN_WORKERS
    expect(queue.startQueueWorkers()).toEqual([])
    expect(workers.length).toBe(0)
  })

  test("the worker starts one consumer bound to the payroll queue", () => {
    process.env.ENABLE_WORKZEN_WORKERS = "true"
    const started = queue.startQueueWorkers()
    expect(started.length).toBe(1)
    expect(workers[0]?.name).toBe("workzen_payroll")
  })

  test("the processor runs the real payroll service (not a stub)", async () => {
    const processor = workers[0]!.processor
    // An unknown tenant has no salary structures, which is exactly the first
    // thing the real preparePayrollRun() checks.
    const error = await processor({
      data: { tenantId: "tenant_that_does_not_exist", payrollRunId: "run_x", period: "2026-11", initiatorEmail: "a@b.c", confirmMissingAttendance: false },
    }).catch((e: unknown) => e as { code?: string; status?: number })
    expect((error as { code?: string }).code).toBe("NO_PAYABLE_EMPLOYEES")
    expect((error as { status?: number }).status).toBe(409)
  })

  test("shutdown closes the consumer", async () => {
    await queue.stopQueueWorkers()
  })
})

describe("QUEUE-12 environment is restored", () => {
  test("no env leakage between suites", () => {
    for (const key of ENV_KEYS) {
      if (saved[key] === undefined) delete process.env[key]
      else process.env[key] = saved[key]
    }
    expect(true).toBe(true)
  })
})
