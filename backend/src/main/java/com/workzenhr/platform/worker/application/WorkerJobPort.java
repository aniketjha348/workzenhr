package com.workzenhr.platform.worker.application;

/**
 * Port implemented by every background job handler (master prompt §14:
 * leave accrual/expiry, attendance aggregation, payroll steps, billing,
 * notifications, ...).
 *
 * <p>This is a foundation-owned port in {@code platform.worker}. Business
 * modules register a handler simply by declaring a Spring bean that
 * implements this interface — the allowed dependency direction is
 * business module -&gt; {@code platform.worker}, never the reverse
 * (ArchUnit-enforced). {@link DailyOpsJob} aggregates every
 * {@code WorkerJobPort} bean except orchestrators, so a handler needs no
 * registry, queue wiring or scheduler changes to join the daily run.
 *
 * <p>Handler contract:
 * <ul>
 *   <li>Return a {@link WorkerJobResult} for business failures instead of
 *       throwing; thrown {@link RuntimeException}s are isolated by the
 *       orchestrator, recorded as a failure result, and do not stop the
 *       remaining handlers.</li>
 *   <li>Propagate {@link WorkerJobContext#correlationId()} into downstream
 *       calls/logs and re-check tenant state before any sensitive write
 *       (§14). Tenant fan-out is the handler's responsibility: this port
 *       deliberately carries no tenant — the scheduler fires once per run,
 *       handlers iterate the tenants they serve.</li>
 *   <li>Be idempotent where the underlying operation allows it: the daily
 *       cron may be re-fired manually and a handler that already posted
 *       today's accrual must no-op safely (the leave ledger stamp makes
 *       accrual posting idempotent by construction).</li>
 * </ul>
 *
 * <p>Registration example (next wave, leave module side — shown as plain
 * text because {@code platform.worker} must NOT import business modules):
 * <pre>{@code
 * @Component
 * public class LeaveAccrualWorkerJob implements WorkerJobPort {
 *
 *     private final LeaveAccrualService leaveAccrualService;
 *         // com.workzenhr.modules.leave.application.LeaveAccrualService
 *
 *     public LeaveAccrualWorkerJob(LeaveAccrualService leaveAccrualService) {
 *         this.leaveAccrualService = leaveAccrualService;
 *     }
 *
 *     @Override public String jobName() { return "leave-accrual"; }
 *
 *     @Override public WorkerJobResult run(WorkerJobContext ctx) {
 *         // fan out per tenant here; skeleton:
 *         int posted = leaveAccrualService.postLeaveAccruals(tenantId, today);
 *         return WorkerJobResult.ok(jobName(), "posted " + posted + " accrual(s)");
 *     }
 * }
 * }</pre>
 * Declaring that bean is the whole registration: {@link DailyOpsJob}
 * injects {@code List<WorkerJobPort>} and will invoke it on the next
 * scheduled run, collecting its result into the {@link DailyOpsSummary}.
 */
public interface WorkerJobPort {

    /** Stable job name used in results/logs, e.g. {@code "leave-accrual"}. */
    String jobName();

    /** Execute the job once for this trigger. */
    WorkerJobResult run(WorkerJobContext ctx);
}
