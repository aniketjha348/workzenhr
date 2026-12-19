package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Payroll-run lifecycle + engine entry points (interface only).
 * The compute itself (payroll-engine* calculators) is NOT ported yet --
 * see docs/modules/payroll.md risk/workstream note. Implementations must
 * call the future engine port and must never recompute inline here.
 */
public interface PayrollRunService {

    PageResponse<PayrollRunResponse> listRuns(String tenantId, Integer page, Integer pageSize);

    PayrollRunResponse createPayrollRun(String tenantId, String actorEmail, PayrollRunCreateRequest request);

    PayrollRunDetailResponse getPayrollRunDetail(String tenantId, String runId, Integer page, Integer pageSize);

    PayrollRunResponse submitPayrollRun(String tenantId, String actorEmail, String runId);

    PayrollRunResponse approvePayrollRun(String tenantId, String actorEmail, String runId);

    /**
     * Wave R1 maker-checker: like the 3-arg approve, but the caller may
     * thread the session role. The controller passes {@code CurrentUser.role()}
     * (easily available at that layer); implementations exempt only an
     * explicit OWNER from the self-approval block. The 3-arg form (no role
     * known) blocks every self-approval. Default delegates to the 3-arg
     * form so other implementations/callers stay source-compatible.
     */
    default PayrollRunResponse approvePayrollRun(String tenantId, String actorEmail, String runId,
                                                String actorRole) {
        return approvePayrollRun(tenantId, actorEmail, runId);
    }

    /**
     * Audit P0 #5 negative-net consent: like the 4-arg approve, but
     * {@code negativeNetConsentEmployeeIds} names the negative-net employees
     * the approver explicitly consented to deduct. Every negative-net employee
     * on the run must be covered or approval stays blocked by the NEGATIVE_NET
     * validation error; the waived ids are persisted on the run. Null/empty
     * behaves exactly like the 4-arg form (pre-consent behaviour), so existing
     * callers stay source- and behaviour-compatible.
     */
    default PayrollRunResponse approvePayrollRun(String tenantId, String actorEmail, String runId,
                                                String actorRole, List<String> negativeNetConsentEmployeeIds) {
        return approvePayrollRun(tenantId, actorEmail, runId, actorRole);
    }

    /** Wave R1: read-only pre-approval validation report (gated payroll:read_all by the controller). */
    PayrollRunValidationReportResponse getValidationReport(String tenantId, String runId);

    /**
     * Read-only variance report against the previous comparable run (same run
     * type and pay-group scope, earlier period, not cancelled/reversed).
     * Gated {@code payroll:read_all} by the controller; never mutates the run.
     */
    PayrollRunVarianceResponse getVarianceReport(String tenantId, String runId);

    PayrollRunResponse cancelPayrollRun(String tenantId, String actorEmail, String runId);

    PayrollRunResponse recalculatePayrollRun(String tenantId, String actorEmail, String runId, PayrollRunRecalculateRequest request);

    PayrollRunResponse markPayrollRunPaid(String tenantId, String actorEmail, String runId);
    RecordPaymentResponse recordBankPayment(String tenantId, String actorEmail, String runId, RecordPaymentRequest request);

    BankAdviceSummaryResponse generateBankAdvice(String tenantId, String actorEmail, String runId, Boolean dryRun);

    String exportPayrollRun(String tenantId, String actorEmail, String runId, String format);

    List<PayslipResponse> listRunPayslipsForExport(String tenantId, String runId);

    /** Wave AC: PAID -> LOCKED (terminal; locked runs can no longer be reversed or recalculated). */
    PayrollRunResponse lockPayrollRun(String tenantId, String actorEmail, String runId);

    /** Wave AC: PAID -> REVERSED (loan recoveries reverted; payslips kept as immutable history). */
    PayrollRunResponse reversePayrollRun(String tenantId, String actorEmail, String runId,
                                         ReversePayrollRunRequest request);
}
