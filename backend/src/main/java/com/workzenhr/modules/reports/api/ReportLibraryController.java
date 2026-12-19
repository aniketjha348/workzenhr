package com.workzenhr.modules.reports.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.reports.application.CustomReportRequest;
import com.workzenhr.modules.reports.application.CustomReportResultDto;
import com.workzenhr.modules.reports.application.CustomReportService;
import com.workzenhr.modules.reports.application.ReportBuilderMetadataResponse;
import com.workzenhr.modules.reports.application.ReportCatalogResponse;
import com.workzenhr.modules.reports.application.ReportCatalogService;
import com.workzenhr.modules.reports.application.SavedReportDeleteResponse;
import com.workzenhr.modules.reports.application.SavedReportExportDto;
import com.workzenhr.modules.reports.application.SavedReportListResponse;
import com.workzenhr.modules.reports.application.SavedReportRequest;
import com.workzenhr.modules.reports.application.SavedReportRowDto;
import com.workzenhr.modules.reports.application.SavedReportService;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Report library, custom builder and saved reports (issue #114).
 *
 * <p>Paths live under the same {@code /api/v1/tenant/reports} base as
 * {@link ReportsController}; literal paths win over its {@code /{report}}
 * mapping. Every endpoint requires {@code reports:read} and takes the tenant
 * from the session. Builder/saved CSV exports are framed as
 * {@code text/csv} attachments and append a {@code reports.exported} row to
 * the settings-owned {@code tenant_audit_log} (visible to admins through the
 * audit log viewer), exactly like the fixed-report exports.
 */
@RestController
@RequestMapping("/api/v1/tenant/reports")
public class ReportLibraryController {

    private static final String READ = "reports:read";

    private final ReportCatalogService reportCatalogService;
    private final CustomReportService customReportService;
    private final SavedReportService savedReportService;
    private final CurrentUserProvider currentUserProvider;
    private final JdbcTemplate jdbc; // may be null in legacy tests -> audit write skipped
    private final Clock clock;

    @Autowired
    public ReportLibraryController(ReportCatalogService reportCatalogService,
                                   CustomReportService customReportService,
                                   SavedReportService savedReportService,
                                   CurrentUserProvider currentUserProvider,
                                   JdbcTemplate jdbc) {
        this(reportCatalogService, customReportService, savedReportService,
                currentUserProvider, jdbc, Clock.systemUTC());
    }

    /** Legacy/test constructor without an audit writer (export audit row is skipped). */
    public ReportLibraryController(ReportCatalogService reportCatalogService,
                                   CustomReportService customReportService,
                                   SavedReportService savedReportService,
                                   CurrentUserProvider currentUserProvider) {
        this(reportCatalogService, customReportService, savedReportService,
                currentUserProvider, null, Clock.systemUTC());
    }

    ReportLibraryController(ReportCatalogService reportCatalogService,
                            CustomReportService customReportService,
                            SavedReportService savedReportService,
                            CurrentUserProvider currentUserProvider,
                            JdbcTemplate jdbc,
                            Clock clock) {
        this.reportCatalogService = reportCatalogService;
        this.customReportService = customReportService;
        this.savedReportService = savedReportService;
        this.currentUserProvider = currentUserProvider;
        this.jdbc = jdbc;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    // ------------------------------------------------------------- library

    @GetMapping("/catalog")
    public ApiResponse<ReportCatalogResponse> catalog() {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(reportCatalogService.catalog());
    }

    @GetMapping("/builder/entities")
    public ApiResponse<ReportBuilderMetadataResponse> builderMetadata() {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(customReportService.metadata());
    }

    @PostMapping("/builder/run")
    public ResponseEntity<?> runBuilder(
            @RequestBody CustomReportRequest request,
            @RequestParam(required = false) String format) {
        CurrentUser user = currentUserProvider.requireTenantUser(READ);
        if ("csv".equals(format)) {
            String entity = request == null || request.entity() == null ? "custom" : request.entity();
            String csv = customReportService.exportCsv(request);
            writeExportAudit(user, entity, "Exported custom " + entity + " report (CSV).");
            return csv(csv, "report-" + entity.toLowerCase(java.util.Locale.ROOT) + ".csv");
        }
        return ResponseEntity.ok(ApiResponse.ok(customReportService.run(request)));
    }

    // --------------------------------------------------------- saved reports

    @GetMapping("/saved")
    public ApiResponse<SavedReportListResponse> listSaved() {
        return ApiResponse.ok(savedReportService.list(currentUserProvider.requireTenantUser(READ)));
    }

    @PostMapping("/saved")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SavedReportRowDto> createSaved(@RequestBody SavedReportRequest request) {
        return ApiResponse.ok(savedReportService.create(
                currentUserProvider.requireTenantUser(READ), request));
    }

    @PatchMapping("/saved/{id}")
    public ApiResponse<SavedReportRowDto> updateSaved(@PathVariable String id,
                                                     @RequestBody SavedReportRequest request) {
        return ApiResponse.ok(savedReportService.update(
                currentUserProvider.requireTenantUser(READ), id, request));
    }

    @DeleteMapping("/saved/{id}")
    public ApiResponse<SavedReportDeleteResponse> deleteSaved(@PathVariable String id) {
        return ApiResponse.ok(savedReportService.delete(
                currentUserProvider.requireTenantUser(READ), id));
    }

    @PostMapping("/saved/{id}/run")
    public ApiResponse<CustomReportResultDto> runSaved(@PathVariable String id) {
        return ApiResponse.ok(savedReportService.run(
                currentUserProvider.requireTenantUser(READ), id));
    }

    @GetMapping("/saved/{id}/export")
    public ResponseEntity<?> exportSaved(@PathVariable String id) {
        CurrentUser user = currentUserProvider.requireTenantUser(READ);
        SavedReportExportDto export = savedReportService.exportCsv(user, id);
        writeExportAudit(user, export.id(),
                "Exported saved report \"" + export.name() + "\" (CSV).");
        return csv(export.csv(), "saved-report-" + export.id() + ".csv");
    }

    // ---------------------------------------------------------------- helpers

    private static ResponseEntity<String> csv(String body, String filename) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(body);
    }

    /**
     * {@code reports.exported} tenant audit, same best-effort contract as the
     * fixed-report export: the export already succeeded, so an audit-store
     * failure never fails the download (and never leaks cross-tenant data).
     */
    private void writeExportAudit(CurrentUser user, String entityId, String summary) {
        if (jdbc == null) {
            return;
        }
        String actorEmail = user.email() != null && !user.email().isBlank()
                ? user.email().trim() : "system";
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
                    entityId,
                    summary,
                    Instant.now(clock));
        } catch (RuntimeException ex) {
            // Audit is best-effort after a successful export (see Javadoc).
        }
    }
}
