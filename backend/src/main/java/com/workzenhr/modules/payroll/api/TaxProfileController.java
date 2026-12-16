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
 * (a body {@code employeeId} is ignored). The upsert honours a
 * client-supplied employee only for callers holding payroll:process (the
 * HR edit dialog); the proof list honours its employee filter for
 * payroll:process OR payroll:read_all holders (the proofs view). Reviewing
 * a declaration or proof needs payroll:process.
 *
 * <p>Audit H-3: the controller computes the AUTHORIZED effective employee
 * from permissions and the service stays param-only ({@code null} employee
 * = authorized workspace scope). Tax-profile reads need
 * {@code payroll:read_all} for workspace scope (explicit {@code mine}
 * narrows a linked holder to their own id); everyone else is bound to
 * their session employee. An unlinked caller without the relevant
 * privilege gets the standard {@code requireEmployeeId()} error instead
 * of a tenant-wide fallback. Proof deletion keeps the Task-3 write rule:
 * a blank session employee may delete only with payroll:process
 * ({@code payroll:read_all} alone never grants delete).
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
        // Audit H-3: payroll:read_all holders keep scope semantics
        // (workspace = null employee unless explicit mine/self narrows a
        // linked holder to their own id, incl. the CSV export); everyone
        // else is forced to their session employee (scope=all ignored).
        String effectiveEmployeeId = effectiveTaxListEmployee(actor, scope);
        if (!"csv".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(ApiResponse.ok(taxProfileService.getTaxProfileList(
                    actor.tenantId(), effectiveEmployeeId, financialYear, scope)));
        }
        List<TaxProfileResponse> profiles = taxProfileService.getTaxProfiles(
                actor.tenantId(), effectiveEmployeeId, financialYear, scope);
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
        // Audit C-2 + H-3: payroll:process OR payroll:read_all holders may
        // list another employee's proofs via the filter (the FE proofs
        // view is gated on read_all); privileged callers without a filter
        // keep their session employee (null when unlinked = authorized
        // workspace). Everyone else is bound to their session employee —
        // an unlinked non-privileged caller gets the requireEmployeeId()
        // error, never the service's tenant-wide blank fallback.
        boolean listPrivileged = holdsPayrollProcess(actor) || holdsReadAll(actor);
        String effectiveEmployeeId;
        if (filter != null && listPrivileged) {
            effectiveEmployeeId = filter;
        } else if (listPrivileged) {
            effectiveEmployeeId = actor.employeeId();
        } else {
            effectiveEmployeeId = sessionEmployeeId(actor);
        }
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
        // Audit H-3 (Task-5 ruling 5): a blank session employee may delete
        // only with payroll:process (privileged cleanup: null employee,
        // the service ownership skip applies); payroll:read_all alone
        // never grants delete. A linked caller passes their session id
        // and the service ownership check remains defence-in-depth.
        String effectiveEmployeeId;
        if (linkedEmployeeId(actor) != null) {
            effectiveEmployeeId = actor.employeeId();
        } else if (holdsPayrollProcess(actor)) {
            effectiveEmployeeId = null;
        } else {
            effectiveEmployeeId = sessionEmployeeId(actor);
        }
        return ApiResponse.ok(taxProfileService.deleteInvestmentProofForActor(
                actor.tenantId(), effectiveEmployeeId, id));
    }

    /**
     * Tax-list scope: payroll:read_all holders pass null (workspace)
     * except explicit mine/self, which narrows a linked holder to their
     * own id (unlinked holder keeps null, as in PayslipController).
     * Non-privileged callers are forced to their session employee.
     */
    private String effectiveTaxListEmployee(CurrentUser actor, String scope) {
        if (holdsReadAll(actor)) {
            return isSelfScope(scope) ? linkedEmployeeId(actor) : null;
        }
        return sessionEmployeeId(actor);
    }

    /** Session employee id, delegating to requireEmployeeId() (standard error) when unlinked. */
    private String sessionEmployeeId(CurrentUser actor) {
        String linked = linkedEmployeeId(actor);
        return linked != null ? linked : currentUserProvider.requireEmployeeId();
    }

    private static String linkedEmployeeId(CurrentUser actor) {
        String employeeId = actor.employeeId();
        return employeeId != null && !employeeId.isBlank() ? employeeId : null;
    }

    private static boolean isSelfScope(String scope) {
        if (scope == null) {
            return false;
        }
        String value = scope.trim();
        return "mine".equalsIgnoreCase(value) || "self".equalsIgnoreCase(value);
    }

    /** Non-requiring permission check (mirrors ExpenseClaimController.holdsAny): "*" holds everything. */
    private static boolean holdsPayrollProcess(CurrentUser actor) {
        return holdsPermission(actor, "payroll:process");
    }

    private static boolean holdsReadAll(CurrentUser actor) {
        return holdsPermission(actor, "payroll:read_all");
    }

    private static boolean holdsPermission(CurrentUser actor, String permission) {
        List<String> permissions = actor.permissions() == null ? List.of() : actor.permissions();
        return permissions.contains("*") || permissions.contains(permission);
    }
}
