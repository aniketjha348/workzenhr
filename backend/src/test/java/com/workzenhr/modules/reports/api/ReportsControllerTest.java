package com.workzenhr.modules.reports.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.reports.application.HeadcountReportDto;
import com.workzenhr.modules.reports.application.HeadcountSummaryDto;
import com.workzenhr.modules.reports.application.ReportKey;
import com.workzenhr.modules.reports.application.ReportQuery;
import com.workzenhr.modules.reports.application.ReportQueryService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wave X reports gates: unknown report first, reports:read, payroll double
 * gate, CSV attachment framing + reports.exported audit (tenant id always
 * from the session user, never the request).
 */
class ReportsControllerTest {

    private ReportQueryService reportQueryService;
    private CurrentUserProvider currentUserProvider;
    private JdbcTemplate jdbc;
    private ReportsController controller;

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("user-1", "tenant-9", "hr@acme.example.com", "HR", "HR_ADMIN",
                "ACTIVE", "emp-1", false, permissions, SessionScope.TENANT);
    }

    @BeforeEach
    void setUp() {
        reportQueryService = mock(ReportQueryService.class);
        currentUserProvider = mock(CurrentUserProvider.class);
        jdbc = mock(JdbcTemplate.class);
        controller = new ReportsController(reportQueryService, currentUserProvider, jdbc);
    }

    @Test
    void unknownReportIsRejectedBeforeAnySessionCheck() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.getReport("nope", null, null, null, null));
        assertEquals(400, ex.status());
        verify(currentUserProvider, never()).requireTenantUser(anyString());
        verify(reportQueryService, never()).getHeadcountReport(any());
    }

    @Test
    void jsonPathReturnsEnvelopePayload() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(reportQueryService.getHeadcountReport(any(ReportQuery.class)))
                .thenReturn(new HeadcountReportDto(List.of(), List.of(),
                        new HeadcountSummaryDto(3, 1, 0, 0.0)));

        ResponseEntity<?> response = controller.getReport("headcount", null, null, null, null);

        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getBody() instanceof ApiResponse<?>);
        assertEquals(3L, ((HeadcountReportDto) ((ApiResponse<?>) response.getBody()).data()).summary().current());
        verify(jdbc, never()).update(any(String.class), any(Object[].class));
    }

    @Test
    void payrollRequiresDoubleGate() {
        org.mockito.Mockito.when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.getReport("payroll", null, null, null, null));
        assertEquals(403, ex.status());
        verify(reportQueryService, never()).getPayrollReport(any());
    }

    @Test
    void csvPathReturnsAttachmentAndWritesExportAudit() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(reportQueryService.exportReport(eq(ReportKey.HEADCOUNT), any(ReportQuery.class)))
                .thenReturn("department,headcount\nEng,3\n");

        ResponseEntity<?> response = controller.getReport("headcount", "csv", null, null, null);

        assertEquals(MediaType.parseMediaType("text/csv"), response.getHeaders().getContentType());
        assertEquals("attachment; filename=\"report-headcount.csv\"",
                response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        assertEquals("department,headcount\nEng,3\n", response.getBody());

        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(anyString(), argsCaptor.capture());
        Object[] args = argsCaptor.getValue();
        // insert args: id, tenant_id, actor_email, actor_role, action, type, entity, summary, at
        assertEquals(9, args.length);
        assertEquals("tenant-9", args[1]);
        assertEquals("hr@acme.example.com", args[2]);
        assertEquals("reports.exported", args[4]);
    }

    @Test
    void csvAuditFailureDoesNotFailTheDownload() {
        when(currentUserProvider.requireTenantUser("reports:read"))
                .thenReturn(user(List.of("reports:read")));
        when(reportQueryService.exportReport(eq(ReportKey.HEADCOUNT), any(ReportQuery.class)))
                .thenReturn("a,b\n1,2\n");
        org.mockito.Mockito.doThrow(new RuntimeException("audit store down"))
                .when(jdbc).update(anyString(), (Object[]) any(Object[].class));

        ResponseEntity<?> response = controller.getReport("headcount", "csv", null, null, null);

        assertEquals(200, response.getStatusCode().value());
        assertEquals("a,b\n1,2\n", response.getBody());
    }
}
