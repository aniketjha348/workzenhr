package com.workzenhr.modules.reports.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.reports.application.CustomReportRequest;
import com.workzenhr.modules.reports.application.CustomReportResultDto;
import com.workzenhr.modules.reports.application.CustomReportService;
import com.workzenhr.modules.reports.application.ReportBuilderMetadataResponse;
import com.workzenhr.modules.reports.application.ReportCatalogResponse;
import com.workzenhr.modules.reports.application.ReportCatalogService;
import com.workzenhr.modules.reports.application.SavedReportExportDto;
import com.workzenhr.modules.reports.application.SavedReportListResponse;
import com.workzenhr.modules.reports.application.SavedReportService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Gate + audit proof for the report library/builder/saved endpoints
 * (issue #114): reports:read on every path, CSV attachment framing, and a
 * tenant-scoped reports.exported audit row with the session actor.
 */
class ReportLibraryControllerTest {

    private ReportCatalogService catalogService;
    private CustomReportService customReportService;
    private SavedReportService savedReportService;
    private CurrentUserProvider currentUserProvider;
    private JdbcTemplate jdbc;
    private ReportLibraryController controller;

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-19T10:00:00Z"), ZoneOffset.UTC);

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("user-1", "tenant-9", "hr@acme.example.com", "HR", "HR_ADMIN",
                "ACTIVE", "emp-1", false, permissions, SessionScope.TENANT);
    }

    @BeforeEach
    void setUp() {
        catalogService = mock(ReportCatalogService.class);
        customReportService = mock(CustomReportService.class);
        savedReportService = mock(SavedReportService.class);
        currentUserProvider = mock(CurrentUserProvider.class);
        jdbc = mock(JdbcTemplate.class);
        controller = new ReportLibraryController(catalogService, customReportService,
                savedReportService, currentUserProvider, jdbc, CLOCK);
    }

    @Test
    void catalogRequiresReportsRead() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(catalogService.catalog()).thenReturn(new ReportCatalogResponse(List.of(), "note"));

        ApiResponse<ReportCatalogResponse> response = controller.catalog();

        assertThat(response.success()).isTrue();
        assertThat(response.data().note()).isEqualTo("note");
        verify(currentUserProvider).requireTenantUser("reports:read");
    }

    @Test
    void builderMetadataRequiresReportsRead() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(customReportService.metadata()).thenReturn(
                new ReportBuilderMetadataResponse(List.of(), List.of(), List.of(), List.of(), 5, 5000));

        assertThat(controller.builderMetadata().data().minCohortSize()).isEqualTo(5);
    }

    @Test
    void builderJsonReturnsTheEnvelope() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        CustomReportResultDto result =
                new CustomReportResultDto(List.of(), List.of(), 0, false, 0, null, false);
        when(customReportService.run(any(CustomReportRequest.class))).thenReturn(result);

        ResponseEntity<?> response = controller.runBuilder(
                new CustomReportRequest("EMPLOYEE", List.of("name"), List.of(), null, null, null, null),
                null);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(((ApiResponse<?>) response.getBody()).data()).isSameAs(result);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void builderCsvIsAnAttachmentAndWritesTheExportAudit() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(customReportService.exportCsv(any(CustomReportRequest.class)))
                .thenReturn("name,department\nAsha,Pune\n");

        ResponseEntity<?> response = controller.runBuilder(
                new CustomReportRequest("EMPLOYEE", List.of("name"), List.of(), null, null, null, null),
                "csv");

        assertThat(response.getHeaders().getContentType())
                .isEqualTo(MediaType.parseMediaType("text/csv"));
        assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .isEqualTo("attachment; filename=\"report-employee.csv\"");
        assertThat(response.getBody()).isEqualTo("name,department\nAsha,Pune\n");

        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(anyString(), argsCaptor.capture());
        Object[] args = argsCaptor.getValue();
        assertThat(args).hasSize(9);
        assertThat(args[1]).isEqualTo("tenant-9");
        assertThat(args[2]).isEqualTo("hr@acme.example.com");
        assertThat(args[4]).isEqualTo("reports.exported");
        assertThat(String.valueOf(args[7])).contains("EMPLOYEE");
    }

    @Test
    void savedExportIsAuditedWithTheReportName() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(savedReportService.exportCsv(any(CurrentUser.class), eq("r-1")))
                .thenReturn(new SavedReportExportDto("r-1", "Probation in Pune", "a,b\n1,2\n"));

        ResponseEntity<?> response = controller.exportSaved("r-1");

        assertThat(response.getBody()).isEqualTo("a,b\n1,2\n");
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(anyString(), argsCaptor.capture());
        Object[] args = argsCaptor.getValue();
        assertThat(args[6]).isEqualTo("r-1");
        assertThat(String.valueOf(args[7])).contains("Probation in Pune");
    }

    @Test
    void auditFailureDoesNotFailTheDownload() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(savedReportService.exportCsv(any(CurrentUser.class), eq("r-1")))
                .thenReturn(new SavedReportExportDto("r-1", "Pune", "x"));
        org.mockito.Mockito.doThrow(new RuntimeException("audit store down"))
                .when(jdbc).update(anyString(), (Object[]) any(Object[].class));

        ResponseEntity<?> response = controller.exportSaved("r-1");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo("x");
    }

    @Test
    void savedListDelegatesToTheService() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(savedReportService.list(any(CurrentUser.class)))
                .thenReturn(new SavedReportListResponse(List.of(), List.of("HR_ADMIN")));

        assertThat(controller.listSaved().data().shareableRoles()).containsExactly("HR_ADMIN");
    }
}
