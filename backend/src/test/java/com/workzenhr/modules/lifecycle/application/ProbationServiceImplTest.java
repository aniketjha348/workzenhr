package com.workzenhr.modules.lifecycle.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.ProbationCandidate;
import com.workzenhr.platform.tenant.ProbationConfirmResult;
import com.workzenhr.platform.tenant.ProbationDirectoryPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Probation projection + confirmation ported from {@code probation.service.server.ts}. */
class ProbationServiceImplTest {

    private static final LifecycleActorContext CTX =
            new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-06-01T10:00:00Z"), ZoneOffset.UTC);

    private ProbationDirectoryPort directory;
    private EmployeeNotificationPort notifications;
    private TenantAuditPort audit;
    private ProbationServiceImpl service;

    @BeforeEach
    void setUp() {
        directory = mock(ProbationDirectoryPort.class);
        notifications = mock(EmployeeNotificationPort.class);
        audit = mock(TenantAuditPort.class);
        service = new ProbationServiceImpl(directory, notifications, audit, new ObjectMapper(), CLOCK);
    }

    private static ProbationCandidate candidate(String id, String name, String joiningDate, Integer months) {
        return new ProbationCandidate(id, name, "EMP-" + id, "Engineer", "Engineering",
                joiningDate, months, false);
    }

    // ---- list --------------------------------------------------------------

    @Test
    void listComputesEndDatesDaysRemainingAndSortsSoonestFirst() {
        when(directory.findOnProbation("tenant-1")).thenReturn(List.of(
                candidate("b", "Bhavna Rao", "2026-04-01", 3),   // ends 2026-07-01 -> +30
                candidate("a", "Asha Iyer", "2026-01-01", 3),    // ends 2026-04-01 -> -61 (overdue)
                candidate("c", "Chirag Shah", "2026-06-01", 6))); // ends 2026-12-01 -> +183

        ProbationListResponseDto response = service.listProbation(CTX);

        assertEquals(3, response.rows().size());
        ProbationDto first = response.rows().get(0);
        assertEquals("a", first.employeeId(), "overdue rows come first");
        assertEquals("2026-04-01", first.probationEndDate());
        assertEquals(-61L, first.daysRemaining());
        assertEquals("Bhavna Rao", response.rows().get(1).employeeName());
        assertEquals(30L, response.rows().get(1).daysRemaining());
        assertEquals(183L, response.rows().get(2).daysRemaining());
        assertEquals(6, response.rows().get(2).probationMonths());
    }

    @Test
    void listDefaultsMissingProbationMonthsToZeroAndKeepsUnparsableJoiningDate() {
        when(directory.findOnProbation("tenant-1")).thenReturn(List.of(
                new ProbationCandidate("x", "Legacy Row", "EMP-9", null, null,
                        "2026-05-01", null, true),
                new ProbationCandidate("y", "Bad Date", "EMP-8", null, null,
                        "not-a-date", 3, false)));

        ProbationListResponseDto response = service.listProbation(CTX);

        assertEquals(0, response.rows().get(0).probationMonths());
        assertEquals("2026-05-01", response.rows().get(0).probationEndDate());
        assertEquals(-31L, response.rows().get(0).daysRemaining());
        assertTrue(response.rows().get(0).confirmed());
        assertEquals("not-a-date", response.rows().get(1).probationEndDate());
        assertNull(response.rows().get(1).daysRemaining());
    }

    @Test
    void listRequiresATenantContext() {
        assertThrows(BusinessException.class,
                () -> service.listProbation(new LifecycleActorContext(" ", "a@b.c", "HR_ADMIN")));
        verifyNoInteractions(directory);
    }

    @Test
    void listHandlesNoProbationRows() {
        when(directory.findOnProbation("tenant-1")).thenReturn(List.of());

        assertEquals(0, service.listProbation(CTX).rows().size());
    }

    // ---- confirm -----------------------------------------------------------

    @Test
    void confirmClaimsTransitionAndNotifiesPlusAudits() {
        Instant effective = LocalDate.parse("2026-06-15").atStartOfDay(ZoneOffset.UTC).toInstant();
        when(directory.confirmProbation(eq("tenant-1"), eq("emp-1"), eq(effective), anyString(), eq("hr@example.com")))
                .thenReturn(ProbationConfirmResult.confirmed("Asha Iyer", "EMP-0001"));

        ProbationConfirmResponseDto response = service.confirmProbation(CTX,
                new ProbationConfirmRequestDto("emp-1", "2026-06-15", "great work"));

        assertEquals("emp-1", response.employee().id());

        ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
        verify(directory).confirmProbation(eq("tenant-1"), eq("emp-1"), eq(effective),
                detail.capture(), eq("hr@example.com"));
        assertTrue(detail.getValue().contains("great work"));
        assertTrue(detail.getValue().contains("effective 2026-06-15"));

        ArgumentCaptor<EmployeeNotification> notification = ArgumentCaptor.forClass(EmployeeNotification.class);
        verify(notifications).notifyEmployee(notification.capture());
        assertEquals("tenant-1", notification.getValue().tenantId());
        assertEquals("emp-1", notification.getValue().employeeId());
        assertEquals("Probation confirmed", notification.getValue().title());

        ArgumentCaptor<String> metadata = ArgumentCaptor.forClass(String.class);
        verify(audit).write(eq("tenant-1"), eq("hr@example.com"), eq("HR_ADMIN"),
                eq("lifecycle.probation.confirmed"), eq("EMPLOYEE"), eq("emp-1"),
                anyString(), metadata.capture());
        assertTrue(metadata.getValue().contains("2026-06-15"));
    }

    @Test
    void confirmWithoutEffectiveDateStampsTheClockInstant() {
        when(directory.confirmProbation(eq("tenant-1"), eq("emp-1"), eq(Instant.parse("2026-06-01T10:00:00Z")),
                anyString(), anyString())).thenReturn(ProbationConfirmResult.confirmed("Asha", "EMP-1"));

        service.confirmProbation(CTX, new ProbationConfirmRequestDto("emp-1", null, null));

        verify(directory).confirmProbation(eq("tenant-1"), eq("emp-1"),
                eq(Instant.parse("2026-06-01T10:00:00Z")), anyString(), anyString());
    }

    @Test
    void confirmUnknownEmployeeIs404() {
        when(directory.confirmProbation(any(), any(), any(), any(), any()))
                .thenReturn(ProbationConfirmResult.notFound());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.confirmProbation(CTX, new ProbationConfirmRequestDto("emp-x", null, null)));

        assertEquals(404, ex.status());
        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        verifyNoInteractions(notifications);
        verifyNoInteractions(audit);
    }

    @Test
    void confirmEmployeeNotOnProbationIs422() {
        when(directory.confirmProbation(any(), any(), any(), any(), any()))
                .thenReturn(ProbationConfirmResult.notOnProbation("Asha", "EMP-1"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.confirmProbation(CTX, new ProbationConfirmRequestDto("emp-1", null, null)));

        assertEquals(422, ex.status());
        assertEquals("NOT_ON_PROBATION", ex.errorCode());
        verifyNoInteractions(notifications);
    }

    @Test
    void confirmRejectsAnImpossibleEffectiveDateBeforeAnyWrite() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.confirmProbation(CTX,
                        new ProbationConfirmRequestDto("emp-1", "2026-13-45", null)));

        assertEquals(400, ex.status());
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        verifyNoInteractions(directory);
    }

    @Test
    void confirmRejectsBlankEmployeeId() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.confirmProbation(CTX, new ProbationConfirmRequestDto(" ", null, null)));

        assertEquals(400, ex.status());
        verifyNoInteractions(directory);
    }

    @Test
    void confirmSurvivesANotificationFailure() {
        when(directory.confirmProbation(any(), any(), any(), any(), any()))
                .thenReturn(ProbationConfirmResult.confirmed("Asha", "EMP-1"));
        org.mockito.Mockito.doThrow(new IllegalStateException("sse exploded"))
                .when(notifications).notifyEmployee(any());

        ProbationConfirmResponseDto response =
                service.confirmProbation(CTX, new ProbationConfirmRequestDto("emp-1", null, null));

        assertEquals("emp-1", response.employee().id());
        verify(audit).write(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void confirmWithoutSideEffectPortsStillSucceeds() {
        ProbationServiceImpl bare = new ProbationServiceImpl(directory);
        when(directory.confirmProbation(any(), any(), any(), any(), any()))
                .thenReturn(ProbationConfirmResult.confirmed("Asha", "EMP-1"));

        assertEquals("emp-1", bare.confirmProbation(CTX,
                new ProbationConfirmRequestDto("emp-1", null, null)).employee().id());
        verify(directory, never()).findOnProbation(any());
    }
}
