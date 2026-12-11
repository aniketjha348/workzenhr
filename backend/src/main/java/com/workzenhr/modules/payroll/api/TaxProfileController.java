package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.DeclarationReviewRequest;
import com.workzenhr.modules.payroll.application.DeclarationSubmitRequest;
import com.workzenhr.modules.payroll.application.InvestmentProofCreateRequest;
import com.workzenhr.modules.payroll.application.InvestmentProofResponse;
import com.workzenhr.modules.payroll.application.InvestmentProofReviewRequest;
import com.workzenhr.modules.payroll.application.TaxProfileResponse;
import com.workzenhr.modules.payroll.application.TaxProfileService;
import com.workzenhr.modules.payroll.application.TaxProfileUpsertRequest;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Employee tax profiles, declarations and investment proofs. The session
 * supplies the tenant, the caller's employee link and the actor email.
 * Declaration submit and proof create bind ONLY to the signed-in employee
 * (a body {@code employeeId} is ignored). The upsert and the proof list
 * honour a client-supplied employee only for callers holding
 * payroll:process (the HR edit dialog / proofs view); everyone else is
 * bound to their session employee. Reviewing a declaration or proof needs
 * payroll:process.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/tax-profiles")
public class TaxProfileController {

    private final TaxProfileService taxProfileService;
    private final CurrentUserProvider currentUserProvider;

    public TaxProfileController(TaxProfileService taxProfileService,
                                CurrentUserProvider currentUserProvider) {
        this.taxProfileService = taxProfileService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ResponseEntity<Object> getTaxProfiles(
            @RequestParam String financialYear,
            @RequestParam(required = false) String format,
            @RequestParam(required = false) String scope) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        if (!"csv".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(ApiResponse.ok(taxProfileService.getTaxProfileList(
                    actor.tenantId(), actor.employeeId(), financialYear, scope)));
        }
        List<TaxProfileResponse> profiles = taxProfileService.getTaxProfiles(
                actor.tenantId(), actor.employeeId(), financialYear, scope);
        List<List<Object>> rows = new java.util.ArrayList<>(profiles.size());
        for (TaxProfileResponse p : profiles) {
            rows.add(List.of(
                    nz(p.employeeId()), nz(p.financialYear()), nz(p.regime()),
                    nz(p.rentPaidAnnual()), nz(p.metroCity()), nz(p.priorEmployerIncome()),
                    nz(p.priorEmployerTds()), nz(p.otherIncome()), nz(p.housePropertyLoss()),
                    nz(p.declarationStatus()), nz(p.submittedAt()), nz(p.reviewedByEmail())));
        }
        String csv = PayrollCsv.toCsv(
                List.of("employeeId", "financialYear", "regime", "rentPaidAnnual", "metroCity",
                        "priorEmployerIncome", "priorEmployerTds", "otherIncome", "housePropertyLoss",
                        "declarationStatus", "submittedAt", "reviewedByEmail"),
                rows);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"tax-profiles-" + safe(financialYear) + ".csv\"")
                .body(csv);
    }

    private static Object nz(Object value) {
        return value == null ? "" : value;
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "all" : value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    @PutMapping
    public ApiResponse<TaxProfileResponse> upsertTaxProfile(@RequestBody TaxProfileUpsertRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        // Audit C-2 (fix round 1): payroll:process holders (HR edit dialog)
        // may target another employee via a non-blank body employeeId;
        // everyone else is bound to their session employee. The service
        // stays session-param-only; submit/proof-create remain session-only.
        String bodyEmployeeId = request.employeeId();
        String effectiveEmployeeId = holdsPayrollProcess(actor) && bodyEmployeeId != null
                && !bodyEmployeeId.isBlank() ? bodyEmployeeId : actor.employeeId();
        return ApiResponse.ok(taxProfileService.upsertTaxProfileForActor(
                actor.tenantId(), effectiveEmployeeId, actor.email(), request));
    }

    @PostMapping("/submit")
    public ApiResponse<TaxProfileResponse> submitDeclaration(
            @RequestBody DeclarationSubmitRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(taxProfileService.submitDeclaration(
                actor.tenantId(), actor.employeeId(), actor.email(), request));
    }

    @PostMapping("/review")
    public ApiResponse<TaxProfileResponse> reviewDeclaration(
            @RequestBody DeclarationReviewRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxProfileService.reviewDeclaration(
                actor.tenantId(), actor.email(), request));
    }

    @GetMapping("/proofs")
    public ApiResponse<java.util.Map<String, Object>> listInvestmentProofs(
            @RequestParam(required = false) String financialYear,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String employeeIdFilter) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        String filter = employeeId != null ? employeeId : employeeIdFilter;
        // Audit C-2: only payroll:process holders may list another
        // employee's proofs via the filter; everyone else stays bound to
        // their session employee (blank stays blank — see Task 5).
        String effectiveEmployeeId = filter != null && holdsPayrollProcess(actor)
                ? filter : actor.employeeId();
        return ApiResponse.ok(java.util.Map.of("rows", taxProfileService.listInvestmentProofsForActorScoped(
                actor.tenantId(), effectiveEmployeeId, financialYear)));
    }

    @PostMapping("/proofs")
    public ApiResponse<InvestmentProofResponse> createInvestmentProof(
            @RequestBody InvestmentProofCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(taxProfileService.createInvestmentProofForActor(
                actor.tenantId(), actor.employeeId(), actor.email(), request));
    }

    @PatchMapping("/proofs")
    public ApiResponse<InvestmentProofResponse> reviewInvestmentProof(
            @RequestBody InvestmentProofReviewRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxProfileService.reviewInvestmentProofForActor(
                actor.tenantId(), actor.email(), request));
    }

    @DeleteMapping("/proofs")
    public ApiResponse<InvestmentProofResponse> deleteInvestmentProof(@RequestParam String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(taxProfileService.deleteInvestmentProofForActor(
                actor.tenantId(), actor.employeeId(), id));
    }

    /** Non-requiring permission check (mirrors ExpenseClaimController.holdsAny): "*" holds everything. */
    private static boolean holdsPayrollProcess(CurrentUser actor) {
        List<String> permissions = actor.permissions() == null ? List.of() : actor.permissions();
        return permissions.contains("*") || permissions.contains("payroll:process");
    }
}
