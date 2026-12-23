package com.workzenhr.modules.billing.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.application.TenantPermissions;
import com.workzenhr.modules.billing.application.PaymentListResponseDTO;
import com.workzenhr.modules.billing.application.TenantBillingChangeRequest;
import com.workzenhr.modules.billing.application.TenantBillingChangeResultDTO;
import com.workzenhr.modules.billing.application.TenantBillingConfirmRequest;
import com.workzenhr.modules.billing.application.TenantBillingPlanDTO;
import com.workzenhr.modules.billing.application.TenantBillingQuoteDTO;
import com.workzenhr.modules.billing.application.TenantBillingQuoteRequest;
import com.workzenhr.modules.billing.application.TenantBillingService;
import com.workzenhr.modules.billing.application.TenantBillingSummaryDTO;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant self-serve billing ({@code /api/v1/tenant/billing/**}).
 *
 * <p>Every handler requires the dedicated {@code billing:manage} permission
 * (OWNER holds it through {@code *} in v1) and takes the tenant id from the
 * authenticated session, never from the request. The path is exempt from the
 * subscription-access denial in the boundary filter so an expired workspace can
 * still reach Billing to recover; authentication, tenant binding, ACTIVE-tenant
 * and verification rules still apply there.
 */
@RestController
@RequestMapping("/api/v1/tenant/billing")
public class TenantBillingController {

    private final TenantBillingService tenantBillingService;
    private final CurrentUserProvider currentUserProvider;

    public TenantBillingController(TenantBillingService tenantBillingService,
                                   CurrentUserProvider currentUserProvider) {
        this.tenantBillingService = tenantBillingService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/summary")
    public ApiResponse<TenantBillingSummaryDTO> summary() {
        CurrentUser user = requireBillingUser();
        return ApiResponse.ok(tenantBillingService.summary(user.tenantId()));
    }

    @GetMapping("/plans")
    public ApiResponse<List<TenantBillingPlanDTO>> plans() {
        CurrentUser user = requireBillingUser();
        return ApiResponse.ok(tenantBillingService.plans(user.tenantId()));
    }

    @PostMapping("/quote")
    public ApiResponse<TenantBillingQuoteDTO> quote(
            @RequestBody(required = false) TenantBillingQuoteRequest request) {
        CurrentUser user = requireBillingUser();
        return ApiResponse.ok(tenantBillingService.quote(user.tenantId(), request));
    }

    @PostMapping("/change")
    public ApiResponse<TenantBillingChangeResultDTO> change(
            @Valid @RequestBody TenantBillingChangeRequest request) {
        CurrentUser user = requireBillingUser();
        return ApiResponse.ok(tenantBillingService.change(
                user.tenantId(), request, user.email(), user.role()));
    }

    @PostMapping("/cancel")
    public ApiResponse<TenantBillingSummaryDTO> cancel() {
        CurrentUser user = requireBillingUser();
        return ApiResponse.ok(tenantBillingService.cancel(
                user.tenantId(), user.email(), user.role()));
    }

    @PostMapping("/resume")
    public ApiResponse<TenantBillingSummaryDTO> resume() {
        CurrentUser user = requireBillingUser();
        return ApiResponse.ok(tenantBillingService.resume(
                user.tenantId(), user.email(), user.role()));
    }

    @GetMapping("/invoices")
    public ApiResponse<PaymentListResponseDTO> invoices(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int pageSize) {
        CurrentUser user = requireBillingUser();
        return ApiResponse.ok(tenantBillingService.invoices(user.tenantId(), page, pageSize));
    }

    @PostMapping("/confirm")
    public ApiResponse<TenantBillingSummaryDTO> confirm(
            @Valid @RequestBody TenantBillingConfirmRequest request) {
        CurrentUser user = requireBillingUser();
        return ApiResponse.ok(tenantBillingService.confirm(user.tenantId(), request));
    }

    /** Billing is a dedicated permission gate; OWNER holds it via the wildcard. */
    private CurrentUser requireBillingUser() {
        return currentUserProvider.requireTenantUser(TenantPermissions.BILLING_MANAGE);
    }
}
