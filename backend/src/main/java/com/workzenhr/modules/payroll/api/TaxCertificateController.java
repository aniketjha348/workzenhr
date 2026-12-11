package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.TaxCertificateAuthenticateRequest;
import com.workzenhr.modules.payroll.application.TaxCertificateImportRequest;
import com.workzenhr.modules.payroll.application.TaxCertificateResponse;
import com.workzenhr.modules.payroll.application.TaxCertificateService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Form-16 style tax certificates. Register reads need payroll:read_all; import,
 * authenticate, publish and withdraw need payroll:process. The "mine" and
 * download endpoints use the session employee link, so a forged X-Employee-Id
 * can no longer fetch another employee certificate.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/tax-certificates")
public class TaxCertificateController {

    private final TaxCertificateService taxCertificateService;
    private final CurrentUserProvider currentUserProvider;

    public TaxCertificateController(TaxCertificateService taxCertificateService,
                                    CurrentUserProvider currentUserProvider) {
        this.taxCertificateService = taxCertificateService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<TaxCertificateResponse>> listTaxCertificates(
            @RequestParam(required = false) String financialYear,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String status) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(taxCertificateService.listTaxCertificates(
                actor.tenantId(), financialYear, employeeId, status));
    }

    @PostMapping
    public ApiResponse<TaxCertificateResponse> importTaxCertificate(
            @RequestBody TaxCertificateImportRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxCertificateService.importTaxCertificate(
                actor.tenantId(), actor.email(), request));
    }

    @GetMapping("/mine")
    public ApiResponse<List<TaxCertificateResponse>> listMyTaxCertificates() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(taxCertificateService.listMyTaxCertificates(
                actor.tenantId(), actor.employeeId()));
    }

    @PostMapping("/{id}/authenticate")
    public ApiResponse<TaxCertificateResponse> authenticateTaxCertificate(
            @PathVariable String id,
            @RequestBody TaxCertificateAuthenticateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxCertificateService.authenticateTaxCertificate(
                actor.tenantId(), actor.email(), id, request));
    }

    @PostMapping("/{id}/publish")
    public ApiResponse<TaxCertificateResponse> publishTaxCertificate(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxCertificateService.publishTaxCertificate(
                actor.tenantId(), actor.email(), id));
    }

    @PostMapping("/{id}/withdraw")
    public ApiResponse<TaxCertificateResponse> withdrawTaxCertificate(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxCertificateService.withdrawTaxCertificate(
                actor.tenantId(), actor.email(), id));
    }

    @GetMapping("/{id}/download")
    public ApiResponse<String> downloadTaxCertificate(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(taxCertificateService.downloadTaxCertificate(
                actor.tenantId(), actor.employeeId(), id));
    }
}
