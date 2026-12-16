package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.payroll.application.ContractorPayslipResponse;
import com.workzenhr.modules.payroll.application.ContractorPortalPasswordLoginRequest;
import com.workzenhr.modules.payroll.application.ContractorService;
import com.workzenhr.modules.payroll.application.ContractorSessionExchangeRequest;
import com.workzenhr.modules.payroll.application.ContractorSessionExchangeResponse;
import com.workzenhr.modules.payroll.application.ContractorSessionLogoutResponse;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/public/contractors — contractor portal SESSIONS (Wave U3/V32).
 * Unauthenticated by design like the token self-view (anyRequest
 * permitAll + the generic {@code PublicEndpointRateLimitFilter} throttle
 * for /api/v1/public/** — POST budget 10/hour per IP|host|path, so each
 * of exchange/logout has its own budget). Possession of the credential
 * is the auth: the long-lived portal token ({@code X-Contractor-Token},
 * or the exchange body's {@code token}) mints a 12h session; afterwards
 * the raw session token in {@code X-Contractor-Session} reads the
 * contractor's own payslips. Missing/wrong/expired/revoked credentials
 * answer the same generic 403 before any data disclosure, and the
 * tenant always comes from the resolved contractor/session row — never
 * from the request. The pre-existing token self-view
 * ({@code GET /payslips} on {@link PublicContractorPayslipController})
 * is unchanged: exchanging never burns the portal token.
 */
@RestController
@RequestMapping("/api/v1/public/contractors")
public class PublicContractorSessionController {

    private final ContractorService contractorService;

    public PublicContractorSessionController(ContractorService contractorService) {
        this.contractorService = contractorService;
    }

    /**
     * POST /session — exchanges the portal token for a 12h portal
     * session. The token may travel in the {@code X-Contractor-Token}
     * header (wins when both are present non-blank) or in the body's
     * {@code token} field. Returns the raw session token exactly once
     * plus the contractor name and expiry — never any payslip data.
     */
    @PostMapping("/session")
    public ApiResponse<ContractorSessionExchangeResponse> exchangeSession(
            @RequestHeader(value = "X-Contractor-Token", required = false) String tokenHeader,
            @RequestBody(required = false) ContractorSessionExchangeRequest request) {
        String token = (tokenHeader != null && !tokenHeader.isBlank())
                ? tokenHeader
                : (request == null ? null : request.token());
        return ApiResponse.ok(contractorService.exchangePortalSession(token));
    }

    /**
     * POST /session/password — exchanges (host-resolved tenant,
     * contractor code, portal password) for the same 12h portal session.
     * Every failure (unresolved host tenant, unknown code, unset or wrong
     * password) answers the identical generic 403 as the session view.
     */
    @PostMapping("/session/password")
    public ApiResponse<ContractorSessionExchangeResponse> exchangeSessionByPassword(
            @RequestBody(required = false) ContractorPortalPasswordLoginRequest request) {
        String tenantId = TenantContextHolder.get()
                .map(TenantContext::tenantId)
                .orElse(null);
        return ApiResponse.ok(contractorService.exchangePortalSessionByPassword(
                tenantId,
                request == null ? null : request.contractorCode(),
                request == null ? null : request.password()));
    }

    /**
     * GET /payslips/session — the session owner's payslips, newest period
     * first (same DTO and {@code year}+{@code month} filter rules as the
     * token view). Requires a live session in {@code X-Contractor-Session}.
     */
    @GetMapping("/payslips/session")
    public ApiResponse<List<ContractorPayslipResponse>> listOwnPayslipsBySession(
            @RequestHeader(value = "X-Contractor-Session", required = false) String sessionToken,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        return ApiResponse.ok(contractorService.listOwnPayslipsByPortalSession(sessionToken, year, month));
    }

    /**
     * POST /session/logout — revokes the session named by
     * {@code X-Contractor-Session}. Idempotent for a known session
     * (repeat calls succeed); unknown/blank tokens answer the same
     * generic 403 as the session view.
     */
    @PostMapping("/session/logout")
    public ApiResponse<ContractorSessionLogoutResponse> logoutSession(
            @RequestHeader(value = "X-Contractor-Session", required = false) String sessionToken) {
        return ApiResponse.ok(contractorService.logoutPortalSession(sessionToken));
    }
}
