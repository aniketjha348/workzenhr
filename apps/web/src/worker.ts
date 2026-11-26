// ---------------------------------------------------------------------------
// Worker entrypoint — the second process of the modular monolith.
//
//   web container     : HTTP only (no workers started)
//   worker container  : ENABLE_WORKZEN_WORKERS=true, this file
//
// Same image, same code, same Postgres, same Redis. The only difference is what
// is running. Nothing here talks to another service over the network.
//
// Run locally:  bun run worker
// ---------------------------------------------------------------------------
import { startQueueWorkers, stopQueueWorkers } from "./lib/server/queue"
import { sweepOrphanedPayrollRuns } from "./lib/server/payroll-run"

process.env.ENABLE_WORKZEN_WORKERS = "true"

const workers = startQueueWorkers()
if (workers.length === 0) {
  console.error("[Worker] No workers started — check ENABLE_WORKZEN_WORKERS and REDIS_URL")
  process.exit(1)
}

console.log(`[Worker] running ${workers.length} consumer(s); pid ${process.pid}`)

// A run row is created before dispatch; a crash in that window leaves an empty
// draft behind. Sweep on start and periodically — the worker owns background
// housekeeping so the web container never does it inside a request.
const sweep = async () => {
  try {
    await sweepOrphanedPayrollRuns()
  } catch (error) {
    console.error("[Worker] orphan sweep failed:", error)
  }
}
await sweep()
const sweepTimer = setInterval(sweep, 15 * 60_000)
sweepTimer.unref?.()

let shuttingDown = false
async function shutdown(signal: string) {
  if (shuttingDown) return
  shuttingDown = true
  console.log(`[Worker] ${signal} received — draining in-flight jobs`)
  clearInterval(sweepTimer)
  await stopQueueWorkers()
  process.exit(0)
}

process.on("SIGTERM", () => void shutdown("SIGTERM"))
process.on("SIGINT", () => void shutdown("SIGINT"))
