/**
 * Platform worker framework — background jobs foundation (master prompt §14).
 *
 * <p>{@code application} holds the port ({@code WorkerJobPort}), its context/result
 * records and the {@code DailyOpsJob} orchestrator; {@code infrastructure} holds the
 * cron scheduler ({@code WorkerScheduler}) and its scheduling configuration.
 *
 * <p>Foundation package: must NOT depend on business modules (ArchUnit-enforced).
 * Business modules register job handlers by implementing {@code WorkerJobPort}
 * (business -&gt; platform.worker is the allowed direction); the orchestrator
 * aggregates every registered handler bean except itself.
 *
 * <p>Backend source ported: background jobs (daily-ops) — src/workers/**, src/worker.ts.
 */
package com.workzenhr.platform.worker;
