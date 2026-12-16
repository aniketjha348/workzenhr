package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.TdsReturnResponse;
import com.workzenhr.modules.payroll.application.TdsReturnService;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * TDS return (statutory quarterly statement). The tenant comes from the
 * authenticated session; reading a return needs payroll:read_all, so an
 * unauthenticated or unrelated caller cannot pull another workspace's TDS data.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/tds-return")
public class TdsReturnController {

    private final TdsReturnService tdsReturnService;
    private final CurrentUserProvider currentUserProvider;

    public TdsReturnController(TdsReturnService tdsReturnService,
                               CurrentUserProvider currentUserProvider) {
        this.tdsReturnService = tdsReturnService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ResponseEntity<Object> getTdsReturn(
            @RequestParam String financialYear,
            @RequestParam Integer quarter,
            @RequestParam(required = false) String format) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        TdsReturnResponse summary = tdsReturnService.getTdsReturn(
                actor.tenantId(), financialYear, quarter, format);
        if (!"csv".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(ApiResponse.ok(summary));
        }
        String csv = PayrollCsv.toCsv(
                List.of("financialYear", "quarter", "totalTds", "totalDeposited", "difference"),
                List.of(List.of(
                        summary.financialYear() == null ? "" : summary.financialYear(),
                        summary.quarter() == null ? "" : summary.quarter(),
                        summary.totalTds() == null ? "" : summary.totalTds(),
                        summary.totalDeposited() == null ? "" : summary.totalDeposited(),
                        summary.difference() == null ? "" : summary.difference())));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"tds-annexure-i-" + safePart(financialYear)
                                + "-q" + quarter + ".csv\"")
                .body(csv);
    }

    private static String safePart(String value) {
        return value == null || value.isBlank() ? "all" : value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
