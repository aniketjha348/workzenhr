package com.workzenhr.modules.reports.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.reports.domain.SavedReport;
import com.workzenhr.modules.reports.infrastructure.SavedReportRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Sharing/ownership rules of saved reports (issue #114): the creator and
 * owners manage, shared roles only view, and an invisible report is a 404.
 */
class SavedReportServiceImplTest {

    private SavedReportRepository repository;
    private CustomReportService customReportService;
    private SavedReportServiceImpl service;

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-19T10:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        repository = mock(SavedReportRepository.class);
        customReportService = mock(CustomReportService.class);
        service = new SavedReportServiceImpl(repository, customReportService, CLOCK);
    }

    private static CurrentUser user(String id, String role, List<String> permissions) {
        return new CurrentUser(id, "tenant-9", id + "@acme.test", "User " + id, role,
                "ACTIVE", null, false, permissions, SessionScope.TENANT);
    }

    private static SavedReport stored(String id, String createdBy, String sharedRoles) {
        SavedReport report = new SavedReport();
        report.setId(id);
        report.setTenantId("tenant-9");
        report.setName("Probation engineers in Pune " + id);
        report.setDefinitionJson(
                "{\"entity\":\"EMPLOYEE\",\"columns\":[\"name\"],\"filters\":[],\"groupBy\":null,"
                        + "\"aggregate\":null,\"aggregateField\":null,\"limit\":null}");
        report.setSharedRoles(sharedRoles);
        report.setCreatedByUserId(createdBy);
        report.setCreatedByEmail(createdBy + "@acme.test");
        return report;
    }

    private static SavedReportRequest request(String name) {
        return new SavedReportRequest(name, "desc", List.of("HR_MANAGER"), false,
                new SavedReportDefinitionDto("EMPLOYEE", List.of("name"), List.of(),
                        null, null, null, null));
    }

    @Test
    void createValidatesTheDefinitionAndStampsTheCreator() {
        when(repository.existsByTenantIdAndNameIgnoreCase("tenant-9", "Probation in Pune"))
                .thenReturn(false);
        when(repository.save(any(SavedReport.class))).thenAnswer(call -> call.getArgument(0));

        SavedReportRowDto row = service.create(
                user("u-1", "HR_ADMIN", List.of("reports:read")), request("Probation in Pune"));

        verify(customReportService).validate(any(CustomReportRequest.class));
        assertThat(row.createdByUserId()).isEqualTo("u-1");
        assertThat(row.sharedRoles()).containsExactly("HR_MANAGER");
        assertThat(row.canEdit()).isTrue();
        assertThat(row.sharedWithMe()).isFalse();
        assertThat(row.definition().entity()).isEqualTo("EMPLOYEE");
    }

    @Test
    void duplicateNameIsAConflict() {
        when(repository.existsByTenantIdAndNameIgnoreCase("tenant-9", "Probation in Pune"))
                .thenReturn(true);

        assertThatThrownBy(() -> service.create(
                user("u-1", "HR_ADMIN", List.of("reports:read")), request("Probation in Pune")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already exists");
        verify(repository, never()).save(any());
    }

    @Test
    void listShowsOwnSharedAndForOwnersEverything() {
        SavedReport own = stored("r-own", "u-1", null);
        SavedReport shared = stored("r-shared", "u-2", "HR_MANAGER");
        SavedReport other = stored("r-other", "u-3", "PAYROLL_ADMIN");
        when(repository.findByTenantIdOrderByPinnedDescUpdatedAtDesc("tenant-9"))
                .thenReturn(List.of(own, shared, other));

        SavedReportListResponse manager = service.list(
                user("u-1", "HR_MANAGER", List.of("reports:read")));
        assertThat(manager.rows()).extracting(SavedReportRowDto::id)
                .containsExactly("r-own", "r-shared");
        assertThat(manager.rows().get(1).sharedWithMe()).isTrue();
        assertThat(manager.rows().get(1).canEdit()).isFalse();

        SavedReportListResponse owner = service.list(
                user("u-9", "OWNER", List.of("*")));
        assertThat(owner.rows()).hasSize(3);
        assertThat(owner.rows()).allMatch(SavedReportRowDto::canEdit);
    }

    @Test
    void nonCreatorCannotUpdateOrDelete() {
        when(repository.findByIdAndTenantId("r-1", "tenant-9"))
                .thenReturn(Optional.of(stored("r-1", "u-2", "HR_MANAGER")));
        CurrentUser actor = user("u-1", "HR_MANAGER", List.of("reports:read"));

        assertThatThrownBy(() -> service.update(actor, "r-1", request("Renamed")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Only the creator");
        assertThatThrownBy(() -> service.delete(actor, "r-1"))
                .isInstanceOf(BusinessException.class);
        verify(repository, never()).delete(any());
    }

    @Test
    void invisibleReportIsNotFoundForRunAndExport() {
        when(repository.findByIdAndTenantId("r-1", "tenant-9"))
                .thenReturn(Optional.of(stored("r-1", "u-2", "PAYROLL_ADMIN")));
        CurrentUser actor = user("u-1", "EMPLOYEE", List.of());

        assertThatThrownBy(() -> service.run(actor, "r-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Report not found");
        assertThatThrownBy(() -> service.exportCsv(actor, "r-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Report not found");
        verify(customReportService, never()).run(any());
    }

    @Test
    void sharedRoleCanRunAndExport() {
        when(repository.findByIdAndTenantId("r-1", "tenant-9"))
                .thenReturn(Optional.of(stored("r-1", "u-2", "HR_MANAGER")));
        when(customReportService.run(any(CustomReportRequest.class)))
                .thenReturn(new CustomReportResultDto(List.of(), List.of(), 0, false, 0, null, false));
        when(customReportService.exportCsv(any(CustomReportRequest.class))).thenReturn("a,b\n1,2\n");
        CurrentUser actor = user("u-1", "HR_MANAGER", List.of("reports:read"));

        assertThat(service.run(actor, "r-1").rows()).isEmpty();
        SavedReportExportDto export = service.exportCsv(actor, "r-1");
        assertThat(export.csv()).isEqualTo("a,b\n1,2\n");
        assertThat(export.name()).contains("Probation engineers");
    }

    @Test
    void pinToggleIsAPartialUpdate() {
        SavedReport report = stored("r-1", "u-1", null);
        when(repository.findByIdAndTenantId("r-1", "tenant-9")).thenReturn(Optional.of(report));
        when(repository.save(any(SavedReport.class))).thenAnswer(call -> call.getArgument(0));

        SavedReportRowDto row = service.update(
                user("u-1", "HR_ADMIN", List.of("reports:read")), "r-1",
                new SavedReportRequest(null, null, null, true, null));

        assertThat(row.pinned()).isTrue();
        assertThat(report.getName()).isEqualTo("Probation engineers in Pune r-1");
        verify(customReportService, never()).validate(any());
    }

    @Test
    void blankNameIsRejected() {
        assertThatThrownBy(() -> service.create(
                user("u-1", "HR_ADMIN", List.of("reports:read")), request("  ")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("name");
        verify(repository, never()).existsByTenantIdAndNameIgnoreCase(anyString(), anyString());
    }
}
