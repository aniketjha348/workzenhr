package com.workzenhr.modules.reports.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.reports.application.ReportKey;
import com.workzenhr.modules.reports.application.ReportQuery;
import com.workzenhr.modules.reports.application.ReportQueryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code GET /api/v1/tenant/reports/{report}} — aggregated reports as JSON, or
 * CSV with {@code ?format=csv}. TS source:
 * {@code D:\hrms\src\modules\reports\api\reports\[report]\route.ts}
 * (via stub {@code src/app/api/v1/tenant/reports/[report]/route.ts}).
 *
 * <p>Gate order preserved (Wave X): unknown report rejected before anything
 * else (TS), then a tenant session holding {@code reports:read}, then
 * payroll's extra double gate ({@code payroll:read_all} or
 * {@code employees:read_salary}) before any payroll read. CSV exports are
 * framed as {@code text/csv} attachments and write a
 * {@code reports.exported} tenant-audit row with the session actor, as in
 * TS. Tenant id for the audit/queries always comes from the server-side
 * session/holder, never from the request.
 */
@RestController
@RequestMapping("/api/v1/tenant/reports")
public class ReportsController {

    private static final String PERMISSION_READ = "reports:read";
    private static final String PERMISSION_PAYROLL_READ_ALL = "payroll:read_all";
    private static final String PERMISSION_READ_SALARY = "employees:read_salary";

    private final ReportQueryService reportQueryService;
    private final CurrentUserProvider currentUserProvider;
    private final JdbcTemplate jdbc; // may be null in legacy tests -> audit write skipped
    private final Clock clock;

    @Autowired
    public ReportsController(ReportQueryService reportQueryService,
                             CurrentUserProvider currentUserProvider,
                             JdbcTemplate jdbc) {
        this(reportQueryService, currentUserProvider, jdbc, Clock.systemUTC());
    }

    /** Legacy/test constructor without an audit writer (export audit row is skipped). */
    public ReportsController(ReportQueryService reportQueryService,
                             CurrentUserProvider currentUserProvider) {
        this(reportQueryService, currentUserProvider, null, Clock.systemUTC());
    }

    ReportsController(ReportQueryService reportQueryService,
                      CurrentUserProvider currentUserProvider,
                      JdbcTemplate jdbc,
                      Clock clock) {
        this.reportQueryService = reportQueryService;
        this.currentUserProvider = currentUserProvider;
        this.jdbc = jdbc;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @GetMapping("/{report}")
    public ResponseEntity<?> getReport(
            @PathVariable String report,
            @RequestParam(required = false) String format,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String locationId,
            @RequestParam(required = false) String employmentType) {
        // TS gate order: unknown report first.
        ReportKey key = ReportKey.fromKey(report)
                .orElseThrow(() -> new BusinessException("Unknown report."));

        CurrentUser user = currentUserProvider.requireTenantUser(PERMISSION_READ);
        if (key == ReportKey.PAYROLL) {
            requirePayrollAccess(user);
        }

        ReportQuery query = new ReportQuery(format, from, to, year,
                departmentId, locationId, employmentType);
        if ("csv".equals(format)) {
            String csv = reportQueryService.exportReport(key, query);
            writeExportAudit(user, key);
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("text/csv"))
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"report-" + key.key() + ".csv\"")
                    .body(csv);
        }
        Object payload = switch (key) {
            case HEADCOUNT -> reportQueryService.getHeadcountReport(query);
            case ATTENDANCE -> reportQueryService.getAttendanceReport(query);
            case LEAVE -> reportQueryService.getLeaveReport(query);
            case PAYROLL -> reportQueryService.getPayrollReport(query);
            case ATTRITION -> reportQueryService.getAttritionReport(query);
            case RECRUITMENT -> reportQueryService.getRecruitmentReport(query);
        };
        return ResponseEntity.ok(ApiResponse.ok(payload));
    }

    /**
     * Compatibility overload without population filters (existing callers and
     * tests). The mapped endpoint above is the one Spring dispatches to.
     */
    public ResponseEntity<?> getReport(String report, String format, String from, String to, Integer year) {
        return getReport(report, format, from, to, year, null, null, null);
    }

    /** Payroll double gate (TS): {@code payroll:read_all} or {@code employees:read_salary}. */
    private static void requirePayrollAccess(CurrentUser user) {
        List<String> permissions = user.permissions() == null ? List.of() : user.permissions();
        boolean allowed = permissions.contains("*")
                || permissions.contains(PERMISSION_PAYROLL_READ_ALL)
                || permissions.contains(PERMISSION_READ_SALARY);
        if (!allowed) {
            throw new BusinessException(com.workzenhr.common.ErrorCodes.FORBIDDEN, 403,
                    "You do not have permission to view payroll reports.");
        }
    }

    /**
     * {@code reports.exported} tenant audit (TS route audit) through the
     * settings-owned {@code tenant_audit_log} table. Best-effort by design:
     * the export already succeeded, so an audit-store failure is swallowed
     * rather than failing the download (documented; the row is insert-only
     * and RLS-guarded, so a failure here never leaks cross-tenant data).
     */
    private void writeExportAudit(CurrentUser user, ReportKey key) {
        if (jdbc == null) {
            return;
        }
        String actorEmail = user.email() != null && !user.email().isBlank()
                ? user.email().trim() : "system";
        String summary = "Exported " + key.key() + " report (CSV).";
        try {
            jdbc.update("""
                    insert into tenant_audit_log
                        (id, tenant_id, actor_email, actor_role, action, entity_type, entity_id, summary, created_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID().toString(),
                    user.tenantId(),
                    actorEmail,
                    user.role(),
                    "reports.exported",
                    "REPORT",
                    key.key(),
                    summary,
                    Instant.now(clock));
        } catch (RuntimeException ex) {
            // Audit is best-effort after a successful export (see Javadoc).
        }
    }
}
