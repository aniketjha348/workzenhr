package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceCorrection;
import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.AttendanceCorrectionRepository;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Attendance correction ↔ approvals engine wiring: creating a request starts
 * the configured ATTENDANCE_CORRECTION chain, and an intermediate approval
 * keeps the request PENDING without touching the attendance record.
 */
class CorrectionApprovalChainWiringTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";
    private static final LocalDate RECORD_DATE = LocalDate.of(2026, 6, 15);

    private AttendanceCorrectionRepository correctionRepository;
    private AttendanceRecordRepository recordRepository;
    private ApprovalChainPort chainPort;
    private EmployeeDirectoryPort directory;
    private AttendanceCorrectionServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        correctionRepository = mock(AttendanceCorrectionRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        ShiftRepository shiftRepository = mock(ShiftRepository.class);
        chainPort = mock(ApprovalChainPort.class);
        directory = mock(EmployeeDirectoryPort.class);
        ObjectProvider<ApprovalChainPort> chainProvider = mock(ObjectProvider.class);
        when(chainProvider.getIfAvailable()).thenReturn(chainPort);
        ObjectProvider<EmployeeDirectoryPort> directoryProvider = mock(ObjectProvider.class);
        when(directoryProvider.getIfAvailable()).thenReturn(directory);

        service = new AttendanceCorrectionServiceImpl(
                correctionRepository, recordRepository, shiftRepository,
                Clock.fixed(Instant.parse("2026-06-16T04:00:00Z"), ZoneId.of("UTC")),
                null, chainProvider, directoryProvider);

        Shift dayShift = new Shift(TENANT, "General", "09:00", "18:00");
        dayShift.setId("shift-1");
        dayShift.setBreakMinutes(60);
        dayShift.setGraceMinutes(15);
        dayShift.setOvertimeAfterMinutes(45);
        dayShift.setIsDefault(Boolean.TRUE);
        lenient().when(shiftRepository.findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(
                TENANT, Boolean.TRUE)).thenReturn(Optional.of(dayShift));
        lenient().when(correctionRepository.save(any())).thenAnswer(inv -> {
            AttendanceCorrection correction = inv.getArgument(0);
            if (correction.getId() == null) {
                correction.setId("corr-1");
            }
            return correction;
        });
    }

    private static CorrectionActorContext employeeCtx() {
        return new CorrectionActorContext(TENANT, "emp@example.com", "EMPLOYEE", "user-1", EMPLOYEE, List.of());
    }

    private static CorrectionActorContext reviewerCtx() {
        return new CorrectionActorContext(TENANT, "hr@example.com", "HR", "user-hr", "hr-emp-1",
                List.of("attendance:approve_corrections"));
    }

    private AttendanceRecord record() {
        AttendanceRecord record = new AttendanceRecord(TENANT, EMPLOYEE, RECORD_DATE);
        record.setId("rec-1");
        record.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 30));
        return record;
    }

    private AttendanceCorrection pending() {
        AttendanceCorrection correction = new AttendanceCorrection(TENANT, "rec-1", EMPLOYEE, "Forgot to punch out");
        correction.setId("corr-1");
        correction.setRequestedCheckOut(LocalDateTime.of(2026, 6, 15, 18, 30));
        correction.setStatus(CorrectionStatus.PENDING);
        return correction;
    }

    @Test
    void createStartsConfiguredChainWithDepartmentCriteria() {
        when(recordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.of(record()));
        when(correctionRepository.findFirstByTenantIdAndAttendanceIdAndStatus(
                TENANT, "rec-1", CorrectionStatus.PENDING)).thenReturn(Optional.empty());
        when(recordRepository.claimCorrectionPending(eq("rec-1"), eq(TENANT), any(), any(), any()))
                .thenReturn(1);
        when(directory.departmentIdOf(TENANT, EMPLOYEE)).thenReturn(Optional.of("dept-1"));

        service.createCorrection(employeeCtx(), new CorrectionCreateRequest(
                "rec-1", null, LocalDateTime.of(2026, 6, 15, 18, 30), "Forgot to punch out"));

        ArgumentCaptor<ApprovalChainPort.StartRequest> captor =
                ArgumentCaptor.forClass(ApprovalChainPort.StartRequest.class);
        verify(chainPort).start(captor.capture());
        assertThat(captor.getValue().module()).isEqualTo("ATTENDANCE_CORRECTION");
        assertThat(captor.getValue().entityType()).isEqualTo("ATTENDANCE_CORRECTION");
        assertThat(captor.getValue().entityId()).isEqualTo("corr-1");
        assertThat(captor.getValue().employeeId()).isEqualTo(EMPLOYEE);
        assertThat(captor.getValue().departmentId()).isEqualTo("dept-1");
    }

    @Test
    void intermediateApprovalKeepsRequestPendingAndRecordUntouched() {
        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT)).thenReturn(Optional.of(pending()));
        when(recordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(record()));
        when(chainPort.hasChain(TENANT, "ATTENDANCE_CORRECTION", "corr-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(ApprovalChainPort.Outcome.CONTINUE, 2));

        AttendanceCorrectionDTO dto = service.reviewCorrection(reviewerCtx(), "corr-1",
                new CorrectionReviewRequest("approve", "fine"));

        assertThat(dto.status()).isEqualTo(CorrectionStatus.PENDING);
        assertThat(dto.pendingApproval()).isTrue();
        assertThat(dto.nextLevel()).isEqualTo(2);
        verify(recordRepository, never()).applyApprovedCorrection(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(correctionRepository, never()).claimReview(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void finalApprovalAppliesTheCorrection() {
        AttendanceCorrection correction = pending();
        AttendanceRecord record = record();
        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT)).thenReturn(Optional.of(correction));
        when(recordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(record));
        when(chainPort.hasChain(TENANT, "ATTENDANCE_CORRECTION", "corr-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(ApprovalChainPort.Outcome.APPROVED, null));
        when(correctionRepository.claimReview(any(), any(), any(), any(), any(), any(), any())).thenReturn(1);
        when(recordRepository.applyApprovedCorrection(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);

        service.reviewCorrection(reviewerCtx(), "corr-1", new CorrectionReviewRequest("approve", null));

        verify(recordRepository).applyApprovedCorrection(
                eq("rec-1"), eq(TENANT), any(), any(), any(), any(), any(), any(),
                eq(CorrectionStatus.APPROVED), any());
    }

    @Test
    void reviewWithoutConfiguredChainBehavesAsBefore() {
        AttendanceCorrection correction = pending();
        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT)).thenReturn(Optional.of(correction));
        when(recordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(record()));
        when(chainPort.hasChain(TENANT, "ATTENDANCE_CORRECTION", "corr-1")).thenReturn(false);
        when(correctionRepository.claimReview(any(), any(), any(), any(), any(), any(), any())).thenReturn(1);
        when(recordRepository.applyApprovedCorrection(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);

        AttendanceCorrectionDTO dto = service.reviewCorrection(reviewerCtx(), "corr-1",
                new CorrectionReviewRequest("approve", null));

        assertThat(dto.pendingApproval()).isNull();
        verify(chainPort, never()).decide(any());
    }
}
