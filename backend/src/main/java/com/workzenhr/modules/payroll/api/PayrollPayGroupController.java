package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.PayrollPayGroupCreateRequest;
import com.workzenhr.modules.payroll.application.PayrollPayGroupPatchRequest;
import com.workzenhr.modules.payroll.application.PayrollPayGroupResponse;
import com.workzenhr.modules.payroll.application.PayrollPayGroupService;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pay groups (Wave R1). Same gates as run management: reads need
 * {@code payroll:read_all}, writes need {@code payroll:process}; tenant
 * and actor always come from the session.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/pay-groups")
public class PayrollPayGroupController {

    private static final String READ = "payroll:read_all";
    private static final String PROCESS = "payroll:process";

    private final PayrollPayGroupService payGroupService;
    private final CurrentUserProvider currentUserProvider;

    public PayrollPayGroupController(PayrollPayGroupService payGroupService,
                                     CurrentUserProvider currentUserProvider) {
        this.payGroupService = payGroupService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<PayrollPayGroupResponse>> listPayGroups() {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(payGroupService.listPayGroups(actor.tenantId()));
    }

    @PostMapping
    public ApiResponse<PayrollPayGroupResponse> createPayGroup(
            @RequestBody PayrollPayGroupCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payGroupService.createPayGroup(actor.tenantId(), actor.email(), request));
    }

    @GetMapping("/{id}")
    public ApiResponse<PayrollPayGroupResponse> getPayGroup(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(payGroupService.getPayGroup(actor.tenantId(), id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<PayrollPayGroupResponse> updatePayGroup(
            @PathVariable String id, @RequestBody PayrollPayGroupPatchRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payGroupService.updatePayGroup(actor.tenantId(), actor.email(), id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<PayrollPayGroupResponse> deletePayGroup(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(payGroupService.deletePayGroup(actor.tenantId(), actor.email(), id));
    }
}
