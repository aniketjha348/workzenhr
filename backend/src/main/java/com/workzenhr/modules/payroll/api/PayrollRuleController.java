package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.PayrollRuleCreateRequest;
import com.workzenhr.modules.payroll.application.PayrollRuleResponse;
import com.workzenhr.modules.payroll.application.PayrollRuleService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payroll rule packs (statutory configuration). Tenant and actor come from the
 * authenticated session; listing needs {@code payroll:read_all}, writing a rule
 * needs {@code payroll:process}. Rule changes are audited by the service with
 * the session actor, so a forged actor header can no longer launder an edit.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/rules")
public class PayrollRuleController {

    private final PayrollRuleService payrollRuleService;
    private final CurrentUserProvider currentUserProvider;

    public PayrollRuleController(PayrollRuleService payrollRuleService,
                                 CurrentUserProvider currentUserProvider) {
        this.payrollRuleService = payrollRuleService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<PayrollRuleResponse>> listPayrollRules() {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(payrollRuleService.listPayrollRules(actor.tenantId()));
    }

    @PostMapping
    public ApiResponse<PayrollRuleResponse> createPayrollRule(
            @RequestBody PayrollRuleCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(payrollRuleService.createPayrollRule(
                actor.tenantId(), actor.email(), request));
    }
}
