package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.ContractorCreateRequest;
import com.workzenhr.modules.payroll.application.ContractorEndRequest;
import com.workzenhr.modules.payroll.application.ContractorFromEmployeeRequest;
import com.workzenhr.modules.payroll.application.ContractorGenerationSummaryResponse;
import com.workzenhr.modules.payroll.application.ContractorPayslipResponse;
import com.workzenhr.modules.payroll.application.ContractorPatchRequest;
import com.workzenhr.modules.payroll.application.ContractorPortalPasswordRequest;
import com.workzenhr.modules.payroll.application.ContractorPortalPasswordResponse;
import com.workzenhr.modules.payroll.application.ContractorPortalTokenResponse;
import com.workzenhr.modules.payroll.application.ContractorResponse;
import com.workzenhr.modules.payroll.application.ContractorService;
import com.workzenhr.modules.payroll.application.ContractorTdsChallanCreateRequest;
import com.workzenhr.modules.payroll.application.ContractorTdsChallanPatchRequest;
import com.workzenhr.modules.payroll.application.ContractorTdsChallanResponse;
import com.workzenhr.modules.payroll.application.ContractorTdsService;
import com.workzenhr.modules.payroll.application.ContractorTdsSummaryResponse;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contractor master + payslip generation (Wave R4). Reads need
 * {@code payroll:read_all}; create/patch/end/generate need
 * {@code payroll:process}. Tenant and actor always come from the session —
 * identity headers are never read. Payslip generation here is the
 * standalone entry point; the unified computeRun hook (assembler-owned) is
 * documented on {@code ContractorServiceImpl}. The 26Q challan register +
 * quarterly summary (V30) lives on {@code ContractorTdsService}:
 * {@code payroll:process} writes, {@code payroll:read_all} reads. Round-3/V3
 * adds {@code GET /tds-26q.txt}: a WorkZenHR-shaped (NOT verified FVU) text
 * export — see {@code Contractor26qExport} — while the summary remains the
 * reconciliation surface.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/contractors")
public class ContractorController {

    private final ContractorService contractorService;
    private final ContractorTdsService contractorTdsService;
    private final CurrentUserProvider currentUserProvider;

    public ContractorController(ContractorService contractorService,
                                ContractorTdsService contractorTdsService,
                                CurrentUserProvider currentUserProvider) {
        this.contractorService = contractorService;
        this.contractorTdsService = contractorTdsService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<ContractorResponse>> listContractors(
            @RequestParam(required = false) String status) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(contractorService.listContractorsForActor(actor.tenantId(), status));
    }

    @PostMapping
    public ApiResponse<ContractorResponse> createContractor(
            @RequestBody ContractorCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorService.createContractorForActor(
                actor.tenantId(), actor.email(), request));
    }

    /**
     * Creates a contractor FROM an existing employee (Wave U3/V32,
     * internal People-sync-lite): identity/bank/statutory facts are
     * copied server-side via {@code ContractorSourcePort}; the body
     * carries only the commercial terms (pay rate, TDS section, optional
     * payment method / contract window / EPF-ESI flags / contractor
     * code — absent code auto-sequences {@code CON-<n>}). Unknown or
     * foreign employee → 404; an ACTIVE contractor already linked to
     * the employee → 409. {@code payroll:process}.
     */
    @PostMapping("/from-employee/{employeeId}")
    public ApiResponse<ContractorResponse> createContractorFromEmployee(
            @PathVariable String employeeId,
            @RequestBody ContractorFromEmployeeRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorService.createContractorFromEmployeeForActor(
                actor.tenantId(), actor.email(), employeeId, request));
    }

    @GetMapping("/{id}")
    public ApiResponse<ContractorResponse> getContractor(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(contractorService.getContractorForActor(actor.tenantId(), id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<ContractorResponse> updateContractor(
            @PathVariable String id,
            @RequestBody ContractorPatchRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorService.updateContractorForActor(
                actor.tenantId(), actor.email(), id, request));
    }

    @PostMapping("/{id}/end-contract")
    public ApiResponse<ContractorResponse> endContract(
            @PathVariable String id,
            @RequestBody(required = false) ContractorEndRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorService.endContractForActor(
                actor.tenantId(), actor.email(), id, request));
    }

    /**
     * Generates contractor payslips for one payroll run (idempotent per
     * contractor/RUN since Wave S2 — a second run for the same period, e.g.
     * OFF_CYCLE/FINAL_SETTLEMENT, generates its own payslips). Unified-run
     * callers inside computeRun use the service directly — see
     * ContractorServiceImpl.
     */
    @PostMapping("/generate-payslips")
    public ApiResponse<ContractorGenerationSummaryResponse> generatePayslips(
            @RequestParam String runId) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorService.generatePayslipsForRun(
                actor.tenantId(), actor.email(), runId));
    }

    /**
     * Lists one contractor's payslips, newest period first (Wave S2).
     * Optional {@code year}+{@code month} filter to a single period (both
     * or neither). Foreign-contractor ids answer 404.
     */
    @GetMapping("/{id}/payslips")
    public ApiResponse<List<ContractorPayslipResponse>> listContractorPayslips(
            @PathVariable String id,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(contractorService.listPayslipsForContractorForActor(
                actor.tenantId(), id, year, month));
    }

    /**
     * Lists every contractor payslip attached to one run (Wave S2).
     * Foreign-run ids answer 404 (never an empty list for a run the caller
     * cannot see).
     */
    @GetMapping("/runs/{runId}/contractor-payslips")
    public ApiResponse<List<ContractorPayslipResponse>> listRunContractorPayslips(
            @PathVariable String runId) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(contractorService.listPayslipsForRunForActor(actor.tenantId(), runId));
    }

    /**
     * Mints/rotates a contractor's portal token (Wave S2). The raw token is
     * returned ONCE here; only its SHA-256 hash is stored, and re-minting
     * burns the previous token. Deliver it out-of-band to the contractor.
     */
    @PostMapping("/{id}/portal-token")
    public ApiResponse<ContractorPortalTokenResponse> mintPortalToken(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorService.mintPortalTokenForActor(
                actor.tenantId(), actor.email(), id));
    }

    /**
     * Sets (or changes) a contractor's portal password (Wave W3/V35). The
     * raw password is hashed server-side and never echoed; the response
     * carries only the set-at instant. Independent of the portal token.
     */
    @PostMapping("/{id}/portal-password")
    public ApiResponse<ContractorPortalPasswordResponse> setPortalPassword(
            @PathVariable String id, @RequestBody ContractorPortalPasswordRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorService.setPortalPasswordForActor(
                actor.tenantId(), actor.email(), id, request));
    }

    // --- 26Q challan register + summary (V30) ---

    /**
     * Records one contractor-TDS challan. Duplicate live serial within
     * (FY, quarter) conflicts (409). {@code payroll:process}.
     */
    @PostMapping("/tds-challans")
    public ApiResponse<ContractorTdsChallanResponse> createTdsChallan(
            @RequestBody ContractorTdsChallanCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorTdsService.createChallanForActor(
                actor.tenantId(), actor.email(), request));
    }

    /**
     * Lists live challans: {@code fy=2026-27} narrows to that FY (optional
     * {@code quarter=1..4}); no fy lists the whole register newest-first.
     * {@code payroll:read_all}.
     */
    @GetMapping("/tds-challans")
    public ApiResponse<List<ContractorTdsChallanResponse>> listTdsChallans(
            @RequestParam(required = false) String fy,
            @RequestParam(required = false) Integer quarter) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(contractorTdsService.listChallansForActor(
                actor.tenantId(), fy, quarter));
    }

    /** Patches a challan's mutable fields (identity fields immutable). {@code payroll:process}. */
    @PatchMapping("/tds-challans/{challanId}")
    public ApiResponse<ContractorTdsChallanResponse> patchTdsChallan(
            @PathVariable String challanId,
            @RequestBody ContractorTdsChallanPatchRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorTdsService.patchChallanForActor(
                actor.tenantId(), actor.email(), challanId, request));
    }

    /** Soft-deletes a challan (leaves lists/summary/serial guard). {@code payroll:process}. */
    @DeleteMapping("/tds-challans/{challanId}")
    public ApiResponse<ContractorTdsChallanResponse> deleteTdsChallan(
            @PathVariable String challanId) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(contractorTdsService.deleteChallanForActor(
                actor.tenantId(), actor.email(), challanId));
    }

    /**
     * Quarterly 26Q summary for one FY ({@code ?fy=2026-27}): per FY
     * quarter, contractor TDS deducted (payslip calendar periods mapped
     * Apr–Mar) vs challan principal recorded, with the difference.
     * {@code payroll:read_all}.
     */
    @GetMapping("/tds-summary")
    public ApiResponse<ContractorTdsSummaryResponse> getTdsSummary(
            @RequestParam String fy) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(contractorTdsService.getSummaryForActor(actor.tenantId(), fy));
    }

    /**
     * Downloads the WorkZenHR-shaped 26Q text export for one FY quarter
     * ({@code ?fy=2026-27&quarter=2}) as a {@code text/plain} attachment —
     * the same content-type handling as the ECR branch of
     * {@code PayrollRunController#exportPayrollRun} (W1). The file is a
     * documented FVU-shaped layout, explicitly NOT a verified FVU/NSDL file
     * (see {@code Contractor26qExport}); nothing is persisted. Invalid
     * fy/quarter answers the service's 400. {@code payroll:read_all}.
     */
    @GetMapping("/tds-26q.txt")
    public ResponseEntity<String> downloadTds26q(
            @RequestParam(required = false) String fy,
            @RequestParam(required = false) Integer quarter) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        String text = contractorTdsService.build26qTextForActor(actor.tenantId(), fy, quarter);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/plain"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"contractor-26q-" + safeFilePart(fy)
                                + "-q" + quarter + ".txt\"")
                .body(text);
    }

    private static String safeFilePart(String value) {
        if (value == null || value.isBlank()) {
            return "all";
        }
        return value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
