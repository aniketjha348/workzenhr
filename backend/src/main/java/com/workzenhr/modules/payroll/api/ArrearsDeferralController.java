package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.PayrollArrearsAssembler;
import com.workzenhr.modules.payroll.application.PayrollArrearsAssembler.ArrearsDeferral;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Arrears per-source deferral endpoints (S5). A deferral postpones one
 * source payslip's revision arrears until a payout period
 * (inclusive-eligible); enrollment consumes the row when its arrears
 * actually persist. Tenant and actor always come from the authenticated
 * session; writes need {@code payroll:process}, reads
 * {@code payroll:read_all} (the same gates as run management).
 *
 * <p>Delegation: this controller injects {@link PayrollArrearsAssembler}
 * directly. The assembler is a Spring {@code @Component} already wired as
 * a bean into the payroll run facade's {@code @Autowired} constructor, so
 * direct injection reuses the production bean (with its JDBC deferral
 * store) instead of forcing a new service facade -- and editing the run
 * facade is outside this slice. The validation-report assembler precedent
 * (a component owned by the facade) shows components in this module are
 * bean-wired, not endpoints; here the deferral API is the assembler's own
 * public surface, so the controller is a thin session/permission shell
 * over it. All tenant scoping, the foreign-source 404, upsert semantics
 * and consumption rules live in the assembler.</p>
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/arrears/deferrals")
public class ArrearsDeferralController {

    private static final String READ = "payroll:read_all";
    private static final String PROCESS = "payroll:process";

    private final PayrollArrearsAssembler arrearsAssembler;
    private final CurrentUserProvider currentUserProvider;

    public ArrearsDeferralController(PayrollArrearsAssembler arrearsAssembler,
                                     CurrentUserProvider currentUserProvider) {
        this.arrearsAssembler = arrearsAssembler;
        this.currentUserProvider = currentUserProvider;
    }

    /** POST body: {sourcePayslipId, deferredUntilYear, deferredUntilMonth, reason}. Upsert per source. */
    public record DeferralCreateRequest(String sourcePayslipId, Integer deferredUntilYear,
                                        Integer deferredUntilMonth, String reason) {
    }

    @PostMapping
    public ApiResponse<ArrearsDeferral> deferSource(@RequestBody DeferralCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(arrearsAssembler.deferSource(actor.tenantId(), actor.email(),
                request == null ? null : request.sourcePayslipId(),
                request == null ? null : request.deferredUntilYear(),
                request == null ? null : request.deferredUntilMonth(),
                request == null ? null : request.reason()));
    }

    /** Revert: deletes the deferral, so the source enrolls at the next payout immediately. */
    @DeleteMapping("/{id}")
    public ApiResponse<ArrearsDeferral> deleteDeferral(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(arrearsAssembler.deleteDeferral(actor.tenantId(), id));
    }

    /** List deferrals; {@code ?sourcePayslipId=} narrows to one source (0 or 1 rows). */
    @GetMapping
    public ApiResponse<List<ArrearsDeferral>> listDeferrals(
            @RequestParam(required = false) String sourcePayslipId) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(arrearsAssembler.listDeferral(actor.tenantId(), sourcePayslipId));
    }
}
