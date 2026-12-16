package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.PayrollGlConfigResponse;
import com.workzenhr.modules.payroll.application.PayrollJournalService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant payroll GL configuration endpoints (slice T10, V29): the
 * bank-clearing account override + accrual-default flag consumed by
 * journal generation.
 *
 * <p>GET returns the <i>effective</i> config — the stored
 * {@code payroll_gl_config} row, or the builder defaults
 * ({@code SALARY_PAYABLE_NET} / "Salary payable (net)" / false) when no
 * row exists yet. PUT upserts the single per-tenant row (blank clearing
 * code is a 400 from the service). Reads need {@code payroll:read_all},
 * writes {@code payroll:process} — the same gates as the journal itself.
 * Tenant always comes from the session.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/gl-config")
public class PayrollGlConfigController {

    private static final String READ = "payroll:read_all";
    private static final String PROCESS = "payroll:process";

    private final PayrollJournalService journalService;
    private final CurrentUserProvider currentUserProvider;

    public PayrollGlConfigController(PayrollJournalService journalService,
                                     CurrentUserProvider currentUserProvider) {
        this.journalService = journalService;
        this.currentUserProvider = currentUserProvider;
    }

    /** PUT body: {clearingAccountCode, clearingAccountName, accrualDefault}. */
    public record GlConfigRequest(String clearingAccountCode, String clearingAccountName,
                                  Boolean accrualDefault) {
    }

    /** GET / — effective GL config (stored row, else builder defaults). */
    @GetMapping
    public ApiResponse<PayrollGlConfigResponse> getGlConfig() {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(journalService.getGlConfig(actor.tenantId()));
    }

    /** PUT / — upsert the tenant GL config row; returns the stored config. */
    @PutMapping
    public ApiResponse<PayrollGlConfigResponse> putGlConfig(@RequestBody GlConfigRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(journalService.upsertGlConfig(actor.tenantId(),
                request == null ? null : request.clearingAccountCode(),
                request == null ? null : request.clearingAccountName(),
                request == null ? null : request.accrualDefault()));
    }
}
