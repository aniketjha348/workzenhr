package com.workzenhr.modules.payroll.api;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.Salary24qExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Salary 24Q-shaped TDS export (Wave BN round-3/W2). Tenant and actor come
 * from the authenticated session ({@code payroll:read_all} required); the
 * response is plain text shaped by {@link Salary24qExportService} - a
 * documented WorkZenHR shape, NOT a verified FVU/NSDL file (the file's own
 * notice line says so).
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/tds")
public class Salary24qController {

    private final Salary24qExportService salary24qExportService;
    private final CurrentUserProvider currentUserProvider;

    public Salary24qController(Salary24qExportService salary24qExportService,
                               CurrentUserProvider currentUserProvider) {
        this.salary24qExportService = salary24qExportService;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * GET /24q.txt?fy=2026-27&amp;quarter=2 - the quarter's 24Q-shaped text
     * as a {@code text/plain} attachment named
     * {@code salary-24q-<fy>-q<n>.txt}.
     */
    @GetMapping("/24q.txt")
    public ResponseEntity<String> download24q(
            @RequestParam String fy,
            @RequestParam(required = false) Integer quarter) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        int resolvedQuarter = quarter == null ? 1 : quarter;
        String text = salary24qExportService.build24qText(actor.tenantId(), fy, resolvedQuarter);
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_PLAIN)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"salary-24q-" + safePart(fy) + "-q" + resolvedQuarter + ".txt\"")
                .body(text);
    }

    private static String safePart(String value) {
        return value == null || value.isBlank() ? "all" : value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
