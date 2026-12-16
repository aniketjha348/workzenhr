package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.payroll.application.ContractorPayslipResponse;
import com.workzenhr.modules.payroll.application.ContractorService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/public/contractors — contractor portal self-view (Wave S2).
 * Unauthenticated by design (anyRequest permitAll + the generic
 * {@code PublicEndpointRateLimitFilter} throttle for /api/v1/public/**,
 * GET budget 60/hour per IP|host|path — verified: the filter's prefix is
 * exactly {@code /api/v1/public}): possession of the portal token (minted
 * by HR via {@code POST /contractors/{id}/portal-token}, SHA-256 hash only
 * at rest) in the {@code X-Contractor-Token} header is the credential —
 * and a missing/wrong/burned/expired token
 * (90-day TTL since V30; pre-V30 legacy tokens never expire until rotated)
 * answers the same generic 403 before any data disclosure. The token identifies the
 * contractor; only their own payslips are ever returned. Since Wave
 * U3/V32 the same token can also be exchanged for a 12h portal session
 * ({@link PublicContractorSessionController}) — this token view is
 * unchanged by that layer: exchanging never burns the portal token.
 */
@RestController
@RequestMapping("/api/v1/public/contractors")
public class PublicContractorPayslipController {

    private final ContractorService contractorService;

    public PublicContractorPayslipController(ContractorService contractorService) {
        this.contractorService = contractorService;
    }

    /**
     * GET /payslips — the token owner's payslips, newest period first.
     * Optional {@code year}+{@code month} filter to a single period (both
     * or neither).
     */
    @GetMapping("/payslips")
    public ApiResponse<List<ContractorPayslipResponse>> listOwnPayslips(
            @RequestHeader(value = "X-Contractor-Token", required = false) String token,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        return ApiResponse.ok(contractorService.listOwnPayslipsByPortalToken(token, year, month));
    }
}
