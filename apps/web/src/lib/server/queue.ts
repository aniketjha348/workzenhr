// ---------------------------------------------------------------------------
// WorkZenHR background job engine (BullMQ).
//
// The web container only ENQUEUES. A separate worker container (same image,
// ENABLE_WORKZEN_WORKERS=true) consumes. Both use the same Postgres, so a
// payroll job is a single transaction against the same data — no distributed
// saga, no outbox, no eventual-consistency window between the run and its
// payslips.
//
// If Redis is unavailable every dispatch returns { queued: false } and the
// caller must run the work inline. That fallback is the reason this module
// can never black-hole a job: a job only exists if a consumer exists.
// ---------------------------------------------------------------------------
import { Queue, Worker, type Job } from "bullmq"
import { redisConnectionOptions } from "./redis"
import { runWithTenantContext } from "./tenant-context"
import { db } from "@/lib/db"
import {
  preparePayrollRun,
  fillQueuedPayrollRun,
} from "./payroll-run"

export type JobType = "PAYROLL_RUN" | "CSV_IMPORT" | "SEND_NOTIFICATION" | "SYSTEM_AUDIT"

export interface PayrollJobData {
  tenantId: string
  payrollRunId: string
  period: string
  initiatorEmail: string
  confirmMissingAttendance: boolean
}

export interface CsvImportJobData {
  tenantId: string
  initiatorEmail: string
  csvText: string
  prefix: string
}

export interface NotificationJobData {
  tenantId?: string
  recipientEmail: string
  subject: string
  body: string
  channel: "EMAIL" | "SMS" | "IN_APP"
}

const QUEUE_PAYROLL = "workzen_payroll"
const QUEUE_IMPORT = "workzen_import"
const QUEUE_NOTIFICATIONS = "workzen_notifications"

const defaultJobOptions = {
  attempts: 3,
  backoff: { type: "exponential" as const, delay: 1000 },
  removeOnComplete: { count: 100 },
  removeOnFail: { count: 500 },
}

/**
 * A dispatch must never hold an HTTP request hostage. Measured on a configured
 * but unreachable Redis: BullMQ's own retries kept the request open for 4
 * minutes. Past this budget we give up and let the caller compute inline.
 */
const DISPATCH_TIMEOUT_MS = Number(process.env.PAYROLL_QUEUE_DISPATCH_TIMEOUT_MS || 4000)

async function withDispatchTimeout<T>(work: Promise<T>): Promise<T | null> {
  let timer: ReturnType<typeof setTimeout> | undefined
  const timeout = new Promise<null>((resolve) => {
    timer = setTimeout(() => resolve(null), DISPATCH_TIMEOUT_MS)
    timer.unref?.()
  })
  try {
    return await Promise.race([work, timeout])
  } finally {
    if (timer) clearTimeout(timer)
  }
}

const queues = new Map<string, Queue>()

function getQueue(name: string): Queue | null {
  const existing = queues.get(name)
  if (existing) return existing
  try {
    const queue = new Queue(name, { connection: redisConnectionOptions("producer"), defaultJobOptions })
    queues.set(name, queue)
    return queue
  } catch (err) {
    console.warn(`[WorkZenHR Queue] Could not initialize queue ${name}:`, err)
    return null
  }
}

/**
 * True when payroll jobs CAN be consumed.
 *
 * Env-only checks are not enough: a deployment can set REDIS_URL and simply
 * forget to run the worker container. `hasPayrollConsumer()` proves a consumer
 * is actually attached before a request switches to async execution.
 */
export function payrollQueueReady(): boolean {
  if (process.env.PAYROLL_QUEUE_DISABLED === "true") return false
  if (!process.env.REDIS_URL && !process.env.REDIS_HOST) return false
  return true
}

/**
 * Asks Redis whether any worker is attached to the payroll queue.
 * Bounded, and false on any error — a request that cannot prove a consumer
 * exists must compute inline rather than park work in a queue nobody drains.
 */
export async function hasPayrollConsumer(): Promise<boolean> {
  if (!payrollQueueReady()) return false
  const queue = getQueue(QUEUE_PAYROLL)
  if (!queue) return false
  try {
    const workers = await withDispatchTimeout(queue.getWorkers())
    if (!workers) {
      console.warn(`[WorkZenHR Queue] Worker probe exceeded ${DISPATCH_TIMEOUT_MS}ms — running inline`)
      return false
    }
    // An empty registry means nobody is draining this queue.
    return Array.isArray(workers) && workers.length > 0
  } catch (err) {
    console.warn("[WorkZenHR Queue] Worker probe failed — running inline:", err)
    return false
  }
}

/**
 * Enqueue an asynchronous payroll batch run.
 * jobId is derived from the run id, so BullMQ itself guarantees one job per run
 * even if the route is retried or two requests race.
 */
export async function dispatchPayrollJob(data: PayrollJobData): Promise<{ queued: boolean; jobId?: string }> {
  if (!payrollQueueReady()) return { queued: false }
  try {
    const queue = getQueue(QUEUE_PAYROLL)
    if (!queue) return { queued: false }
    const job = await withDispatchTimeout(
      queue.add("process_payroll", data, { jobId: `payroll-${data.payrollRunId}` }),
    )
    if (!job) {
      console.warn(`[WorkZenHR Queue] Payroll dispatch exceeded ${DISPATCH_TIMEOUT_MS}ms — running inline`)
      return { queued: false }
    }
    return { queued: true, jobId: job.id }
  } catch (err) {
    console.warn("[WorkZenHR Queue] Payroll dispatch failed, caller must run inline:", err)
    return { queued: false }
  }
}

/**
 * CSV import has no consumer yet, so this deliberately refuses to enqueue rather
 * than queue work that would never run. Wire a processor first.
 */
export async function dispatchCsvImportJob(data: CsvImportJobData): Promise<{ queued: boolean; jobId?: string }> {
  console.warn("[WorkZenHR Queue] No CSV import consumer is running — import must stay synchronous", data.tenantId)
  return { queued: false }
}

/** Notifications are still sent inline by the mailer; no consumer is registered. */
export async function dispatchNotificationJob(data: NotificationJobData): Promise<{ queued: boolean; jobId?: string }> {
  console.warn("[WorkZenHR Queue] No notification consumer is running — send inline", data.recipientEmail)
  return { queued: false }
}

let workers: Worker[] = []

/**
 * Starts the consumers. Called only from the worker entrypoint — never from the
 * Next.js server — so the web container stays request-only.
 */
export function startQueueWorkers() {
  if (process.env.ENABLE_WORKZEN_WORKERS !== "true") return workers

  const payrollWorker = new Worker(
    QUEUE_PAYROLL,
    async (job: Job<PayrollJobData>) => {
      const { tenantId, payrollRunId, period, initiatorEmail, confirmMissingAttendance } = job.data
      // The request path primes tenant context in route(); a job must do the same
      // or every tenant-scoped query hits Postgres RLS with app.tenant_id unset
      // (zero rows, and writes rejected by WITH CHECK).
      return runWithTenantContext(tenantId, async () => {
        const prepared = await preparePayrollRun({ tenantId, period, confirmMissingAttendance })
        // A dispatch that timed out in the request path may still have been
        // enqueued and then filled inline, so this job can arrive second. The
        // atomic DRAFT claim decides the winner: the loser is a no-op, not a
        // failure worth retrying.
        const filled = await fillQueuedPayrollRun(prepared, { tenantId, runId: payrollRunId, actorEmail: initiatorEmail })
          .then(() => true)
          .catch((e: unknown) => {
            if ((e as { code?: string })?.code === "RUN_NOT_FILLABLE") return false
            throw e
          })
        if (!filled) {
          console.log(`[Worker] payroll ${job.id} skipped: run ${payrollRunId} was already filled`)
          return { skipped: true as const, payslips: 0, net: 0, failures: 0 }
        }
        return {
          skipped: false as const,
          payslips: prepared.payslipRows.length,
          net: prepared.totals.net,
          failures: prepared.failures.length,
        }
      })
    },
    { connection: redisConnectionOptions("consumer"), concurrency: Number(process.env.PAYROLL_WORKER_CONCURRENCY || 2) },
  )

  payrollWorker.on("completed", (job, result) => {
    console.log(`[Worker] payroll ${job.id} done:`, JSON.stringify(result))
  })

  payrollWorker.on("failed", async (job, err) => {
    console.error(`[Worker] payroll ${job?.id} failed (attempt ${job?.attemptsMade}):`, err.message)
    const data = job?.data as PayrollJobData | undefined
    if (!data?.tenantId || !data?.payrollRunId) return
    // A queued run that fails leaves an empty DRAFT behind and the UI polls it
    // forever. Record the failure on the run itself so the screen can stop
    // spinning and say why. Only the final attempt writes it.
    const finalAttempt = (job?.attemptsMade ?? 0) >= (job?.opts?.attempts ?? 1)
    if (!finalAttempt) return
    await runWithTenantContext(data.tenantId, () =>
      db.payrollRun
        .updateMany({
          where: { id: data.payrollRunId, tenantId: data.tenantId, status: "DRAFT", employeeCount: 0 },
          data: { status: "CANCELLED", note: `Worker failed: ${err.message}`.slice(0, 500) },
        })
        .catch((e: Error) => console.error("[Worker] could not mark the failed run:", e.message)),
    )
  })

  workers = [payrollWorker]
  console.log("[Worker] payroll worker started")
  return workers
}

/** Graceful shutdown for container stops (SIGTERM). */
export async function stopQueueWorkers() {
  await Promise.all(workers.map((w) => w.close()))
  workers = []
  for (const queue of queues.values()) await queue.close()
  queues.clear()
}
