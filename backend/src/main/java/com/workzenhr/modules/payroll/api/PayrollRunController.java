package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.BankAdviceSummaryResponse;
import com.workzenhr.modules.payroll.application.PageResponse;
import com.workzenhr.modules.payroll.application.PayrollApproveRequest;
import com.workzenhr.modules.payroll.application.PayrollRunCreateRequest;
import com.workzenhr.modules.payroll.application.PayrollRunDetailResponse;
import com.workzenhr.modules.payroll.application.PayrollRunRecalculateRequest;
import com.workzenhr.modules.payroll.application.PayrollRunResponse;
import com.workzenhr.modules.payroll.application.PayrollRunService;
import com.workzenhr.modules.payroll.application.PayrollRunValidationReportResponse;
import com.workzenhr.modules.payroll.application.PayrollRunVarianceResponse;
import com.workzenhr.modules.payroll.application.RecordPaymentRequest;
import com.workzenhr.modules.payroll.application.ReversePayrollRunRequest;
import com.workzenhr.modules.payroll.application.RecordPaymentResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payroll run endpoints. Identity and tenant always come from the authenticated
 * session (master prompt §5.1/§8): the tenant is the session's tenant, and the
 * actor is the session's email — there are no identity headers to spoof.
 *
 * <p>Permission gates mirror the TS routes: reads need {@code payroll:read_all},
 * preparation/processing needs {@code payroll:process}, approval needs
 * {@code payroll:approve}. Denying by default is the provider's job; a missing
 * permission is a 403 with a stable error code.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/runs")
public class PayrollRunController {

    private static final String READ = "payroll:read_all";
    private static final String PROCESS = "payroll:process";
    private static final String APPROVE = "payroll:approve";

    private final PayrollRunService payrollRunService;
    private final CurrentUserProvider currentUserProvider;

    public PayrollRunController(PayrollRunService payrollRunService,
                                CurrentUserProvider currentUserProvider) {
        this.payrollRunService = payrollRunService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<PageResponse<PayrollRunResponse>> listRuns(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(payrollRunService.listRuns(actor.tenantId(), page, pageSize));
    }

    @PostMapping
    public ApiResponse<PayrollRunResponse> createPayrollRun(@Valid @RequestBody PayrollRunCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payrollRunService.createPayrollRun(actor.tenantId(), actor.email(), request));
    }

    @GetMapping("/{id}")
    public ApiResponse<PayrollRunDetailResponse> getPayrollRunDetail(
            @PathVariable String id,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(payrollRunService.getPayrollRunDetail(actor.tenantId(), id, page, pageSize));
    }

    @PostMapping("/{id}/submit")
    public ApiResponse<PayrollRunResponse> submitPayrollRun(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payrollRunService.submitPayrollRun(actor.tenantId(), actor.email(), id));
    }

    @PostMapping("/{id}/approve")
    public ApiResponse<PayrollRunResponse> approvePayrollRun(
            @PathVariable String id,
            @Valid @RequestBody(required = false) PayrollApproveRequest body) {
        CurrentUser actor = currentUserProvider.requireTenantUser(APPROVE);
        // Wave R1 maker-checker: session role is threaded so only OWNER is
        // exempt from the preparer-cannot-approve-own-run block. Negative-net
        // consent is validated + recorded server-side (audit P0 #5).
        return ApiResponse.ok(payrollRunService.approvePayrollRun(
                actor.tenantId(), actor.email(), id, actor.role(),
                body == null ? null : body.negativeNetConsentEmployeeIds()));
    }

    /** Wave R1: read-only validation report (same read gate as the run detail). */
    @GetMapping("/{id}/validation-report")
    public ApiResponse<PayrollRunValidationReportResponse> getValidationReport(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(payrollRunService.getValidationReport(actor.tenantId(), id));
    }

    /** Current vs previous run deltas; read-only, same read gate as the run detail. */
    @GetMapping("/{id}/variance")
    public ApiResponse<PayrollRunVarianceResponse> getVarianceReport(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(payrollRunService.getVarianceReport(actor.tenantId(), id));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<PayrollRunResponse> cancelPayrollRun(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payrollRunService.cancelPayrollRun(actor.tenantId(), actor.email(), id));
    }

    @PostMapping("/{id}/recalculate")
    public ApiResponse<PayrollRunResponse> recalculatePayrollRun(
            @PathVariable String id,
            @RequestBody(required = false) PayrollRunRecalculateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payrollRunService.recalculatePayrollRun(
                actor.tenantId(), actor.email(), id, request));
    }

    @PostMapping("/{id}/mark-paid")
    public ApiResponse<PayrollRunResponse> markPayrollRunPaid(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payrollRunService.markPayrollRunPaid(actor.tenantId(), actor.email(), id));
    }

    @PostMapping("/{id}/lock")
    public ApiResponse<PayrollRunResponse> lockPayrollRun(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(APPROVE);
        return ApiResponse.ok(payrollRunService.lockPayrollRun(actor.tenantId(), actor.email(), id));
    }

    @PostMapping("/{id}/reverse")
    public ApiResponse<PayrollRunResponse> reversePayrollRun(@PathVariable String id,
                                                             @RequestBody(required = false) ReversePayrollRunRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(APPROVE);
        return ApiResponse.ok(payrollRunService.reversePayrollRun(actor.tenantId(), actor.email(), id, request));
    }

    @PostMapping("/{id}/record-payment")
    public ApiResponse<RecordPaymentResponse> recordBankPayment(
            @PathVariable String id,
            @RequestBody RecordPaymentRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payrollRunService.recordBankPayment(
                actor.tenantId(), actor.email(), id, request));
    }

    /**
     * GET /{id}/export — payslip / statutory export.
     *
     * <p>{@code format=bank-advice&dryRun=1} returns the JSON advice summary
     * (nothing persisted either way). {@code format=ecr} streams the ECR text
     * as a {@code text/plain} attachment (Wiring W1); {@code format=esi}/
     * {@code esic} and {@code format=pt} stream their CSV sheets as
     * {@code text/csv} attachments. Any other request (including blank or
     * unknown formats) streams the payslip CSV as an attachment, matching the
     * TS byte-stream behaviour and the reports module's {@code text/csv}
     * convention.
     *
     * <p>Permission split (audit finding H1): {@code format=bank-advice} is the
     * bank payment instruction and needs {@code payroll:approve} — a
     * {@code payroll:read_all} holder could previously generate the payment
     * file. Every other format stays on {@code payroll:read_all}. Read the
     * capability first, then branch, so an approver is checked once.
     */
    @GetMapping("/{id}/export")
    public ResponseEntity<Object> exportPayrollRun(
            @PathVariable String id,
            @RequestParam(required = false) String format,
            @RequestParam(required = false) String dryRun) {
        boolean bankAdvice = format != null && "bank-advice".equalsIgnoreCase(format.trim());
        CurrentUser actor = currentUserProvider.requireTenantUser(bankAdvice ? APPROVE : READ);
        if (bankAdvice && "1".equals(dryRun)) {
            BankAdviceSummaryResponse summary = payrollRunService.generateBankAdvice(
                    actor.tenantId(), actor.email(), id, Boolean.TRUE);
            return ResponseEntity.ok(ApiResponse.ok(summary));
        }
        String csv = payrollRunService.exportPayrollRun(actor.tenantId(), actor.email(), id,
                format == null || format.isBlank() ? "csv" : format);
        String normalized = format == null ? "" : format.trim().toLowerCase(java.util.Locale.ROOT);
        boolean ecr = "ecr".equals(normalized);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(ecr ? "text/plain" : "text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"payroll-" + sanitizeFilePart(id) + (ecr ? ".txt" : ".csv") + "\"")
                .body(csv);
    }

    private static String sanitizeFilePart(String value) {
        if (value == null || value.isBlank()) {
            return "run";
        }
        return value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
