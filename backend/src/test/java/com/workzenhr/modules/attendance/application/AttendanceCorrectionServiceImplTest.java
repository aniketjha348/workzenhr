package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceCorrection;
import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.AttendanceCorrectionRepository;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Correction rules mirror TS: create validates the effective punch pair
 * (future / out≤in / no check-in / record-date window) and claims the record
 * for exactly one pending correction; approve applies the corrected punches
 * and recomputes status/late/worked/overtime from the shift; reject touches
 * only statuses; self-review is refused.
 */
@ExtendWith(MockitoExtension.class)
class AttendanceCorrectionServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";
    private static final String HR_EMPLOYEE = "hr-emp-1";
    private static final LocalDate RECORD_DATE = LocalDate.of(2026, 6, 15);

    @Mock
    private AttendanceCorrectionRepository correctionRepository;

    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;

    @Mock
    private ShiftRepository shiftRepository;

    private AttendanceCorrectionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AttendanceCorrectionServiceImpl(
                correctionRepository,
                attendanceRecordRepository,
                shiftRepository,
                Clock.fixed(Instant.parse("2026-06-16T04:00:00Z"), ZoneId.of("UTC")));

        Shift dayShift = new Shift(TENANT, "General", "09:00", "18:00");
        dayShift.setId("shift-1");
        dayShift.setBreakMinutes(60);
        dayShift.setGraceMinutes(15);
        dayShift.setOvertimeAfterMinutes(45);
        dayShift.setIsDefault(Boolean.TRUE);
        lenient()
                .when(shiftRepository.findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(
                        TENANT, Boolean.TRUE))
                .thenReturn(Optional.of(dayShift));
        lenient().when(correctionRepository.save(any())).thenAnswer(inv -> {
            AttendanceCorrection correction = inv.getArgument(0);
            if (correction.getId() == null) {
                correction.setId("corr-1");
            }
            return correction;
        });
    }

    private CorrectionActorContext employeeCtx() {
        return new CorrectionActorContext(TENANT, "emp@example.com", "EMPLOYEE", "user-1", EMPLOYEE, List.of());
    }

    private CorrectionActorContext reviewerCtx() {
        return new CorrectionActorContext(
                TENANT, "hr@example.com", "HR", "user-hr", HR_EMPLOYEE, List.of("attendance:approve_corrections"));
    }

    private AttendanceRecord record(LocalDateTime checkIn, LocalDateTime checkOut) {
        AttendanceRecord record = new AttendanceRecord(TENANT, EMPLOYEE, RECORD_DATE);
        record.setId("rec-1");
        record.setCheckIn(checkIn);
        record.setCheckOut(checkOut);
        return record;
    }

    private AttendanceCorrection pendingCorrection(LocalDateTime reqIn, LocalDateTime reqOut) {
        AttendanceCorrection correction = new AttendanceCorrection(TENANT, "rec-1", EMPLOYEE, "Forgot to punch out");
        correction.setId("corr-1");
        correction.setRequestedCheckIn(reqIn);
        correction.setRequestedCheckOut(reqOut);
        correction.setStatus(CorrectionStatus.PENDING);
        return correction;
    }

    @Test
    void createCorrectionClaimsRecordAndStoresRequestedPunches() {
        AttendanceRecord existing = record(LocalDateTime.of(2026, 6, 15, 9, 30), null);
        when(attendanceRecordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.of(existing));
        when(correctionRepository.findFirstByTenantIdAndAttendanceIdAndStatus(
                        TENANT, "rec-1", CorrectionStatus.PENDING))
                .thenReturn(Optional.empty());
        when(attendanceRecordRepository.claimCorrectionPending(
                        eq("rec-1"), eq(TENANT), eq(CorrectionStatus.PENDING), any(), any()))
                .thenReturn(1);

        AttendanceCorrectionDTO dto = service.createCorrection(
                employeeCtx(),
                new CorrectionCreateRequest(
                        "rec-1", null, LocalDateTime.of(2026, 6, 15, 18, 30), "Forgot to punch out"));

        verify(attendanceRecordRepository)
                .claimCorrectionPending(
                        eq("rec-1"), eq(TENANT), eq(CorrectionStatus.PENDING), eq(CorrectionStatus.PENDING), any());
        assertThat(dto.id()).isEqualTo("corr-1");
        assertThat(dto.attendanceId()).isEqualTo("rec-1");
        assertThat(dto.employeeId()).isEqualTo(EMPLOYEE);
        assertThat(dto.date()).isEqualTo(RECORD_DATE);
        assertThat(dto.requestedCheckIn()).isNull();
        assertThat(dto.requestedCheckOut()).isEqualTo(LocalDateTime.of(2026, 6, 15, 18, 30));
        assertThat(dto.status()).isEqualTo(CorrectionStatus.PENDING);
        assertThat(dto.reason()).isEqualTo("Forgot to punch out");
    }

    @Test
    void createCorrectionRejectsWhenPendingAlreadyExists() {
        AttendanceRecord existing = record(LocalDateTime.of(2026, 6, 15, 9, 30), null);
        when(attendanceRecordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.of(existing));
        when(correctionRepository.findFirstByTenantIdAndAttendanceIdAndStatus(
                        TENANT, "rec-1", CorrectionStatus.PENDING))
                .thenReturn(Optional.of(pendingCorrection(null, LocalDateTime.of(2026, 6, 15, 18, 30))));

        assertThatThrownBy(() -> service.createCorrection(
                        employeeCtx(),
                        new CorrectionCreateRequest(
                                "rec-1", null, LocalDateTime.of(2026, 6, 15, 18, 30), "Forgot again")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already awaiting review");
        verify(attendanceRecordRepository, never()).claimCorrectionPending(any(), any(), any(), any(), any());
        verify(correctionRepository, never()).save(any());
    }

    @Test
    void createCorrectionRejectsCheckOutOnlyCorrectionOnCheckInlessRecord() {
        AttendanceRecord absent = record(null, null);
        absent.setStatus(AttendanceStatus.ABSENT);
        when(attendanceRecordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.of(absent));

        assertThatThrownBy(() -> service.createCorrection(
                        employeeCtx(),
                        new CorrectionCreateRequest(
                                "rec-1", null, LocalDateTime.of(2026, 6, 15, 18, 30), "I was present")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("has no check-in");
    }

    @Test
    void createCorrectionRejectsOtherEmployeesRecord() {
        when(attendanceRecordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createCorrection(
                        employeeCtx(),
                        new CorrectionCreateRequest(
                                "rec-1", LocalDateTime.of(2026, 6, 15, 9, 0), null, "Wrong day")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Attendance record not found");
    }

    @Test
    void approveAppliesCorrectedPunchesAndRecomputesFacts() {
        AttendanceCorrection pending = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        AttendanceRecord existing = record(
                LocalDateTime.of(2026, 6, 15, 9, 0), LocalDateTime.of(2026, 6, 15, 18, 0));
        AttendanceCorrection approved = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        approved.setStatus(CorrectionStatus.APPROVED);
        approved.setReviewerEmail("hr@example.com");

        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT))
                .thenReturn(Optional.of(pending), Optional.of(approved));
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(existing));
        when(correctionRepository.claimReview(
                        eq("corr-1"), eq(TENANT), eq(CorrectionStatus.PENDING), any(), any(), any(), any()))
                .thenReturn(1);
        when(attendanceRecordRepository.applyApprovedCorrection(
                        eq("rec-1"), eq(TENANT), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);

        AttendanceCorrectionDTO dto = service.reviewCorrection(
                reviewerCtx(), "corr-1", new CorrectionReviewRequest("approve", "Looks right"));

        ArgumentCaptor<CorrectionStatus> statusCaptor = ArgumentCaptor.forClass(CorrectionStatus.class);
        ArgumentCaptor<Integer> lateCaptor = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> workedCaptor = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> overtimeCaptor = ArgumentCaptor.forClass(Integer.class);
        verify(attendanceRecordRepository)
                .applyApprovedCorrection(
                        eq("rec-1"),
                        eq(TENANT),
                        eq(LocalDateTime.of(2026, 6, 15, 9, 30)),
                        eq(LocalDateTime.of(2026, 6, 15, 19, 30)),
                        eq(AttendanceStatus.LATE),
                        lateCaptor.capture(),
                        workedCaptor.capture(),
                        overtimeCaptor.capture(),
                        eq(CorrectionStatus.APPROVED),
                        any());
        // 09:30 vs 09:00 start − grace 15 → LATE 15. Raw 600 − break 60 = 540 worked.
        // Raw 600 − scheduled 540 = 60 > 45 → overtime 60.
        assertThat(lateCaptor.getValue()).isEqualTo(15);
        assertThat(workedCaptor.getValue()).isEqualTo(540);
        assertThat(overtimeCaptor.getValue()).isEqualTo(60);
        verify(correctionRepository)
                .claimReview(
                        eq("corr-1"),
                        eq(TENANT),
                        eq(CorrectionStatus.PENDING),
                        statusCaptor.capture(),
                        eq("hr@example.com"),
                        eq("Looks right"),
                        any());
        assertThat(statusCaptor.getValue()).isEqualTo(CorrectionStatus.APPROVED);
        assertThat(dto.status()).isEqualTo(CorrectionStatus.APPROVED);
        assertThat(dto.date()).isEqualTo(RECORD_DATE);
    }

    @Test
    void approveIsBlockedWhenThePayrollPeriodIsLocked() {
        AttendanceCorrection pending = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        AttendanceRecord existing = record(
                LocalDateTime.of(2026, 6, 15, 9, 0), LocalDateTime.of(2026, 6, 15, 18, 0));
        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT))
                .thenReturn(Optional.of(pending));
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT))
                .thenReturn(Optional.of(existing));
        com.workzenhr.platform.tenant.PayrollPeriodLockPort lockPort =
                org.mockito.Mockito.mock(com.workzenhr.platform.tenant.PayrollPeriodLockPort.class);
        lenient().when(lockPort.isLocked(TENANT, RECORD_DATE)).thenReturn(true);
        service.setPayrollPeriodLockPort(lockPort);

        assertThatThrownBy(() -> service.reviewCorrection(
                        reviewerCtx(), "corr-1", new CorrectionReviewRequest("approve", "Looks right")))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.errorCode()).isEqualTo("PAYROLL_LOCKED");
                    assertThat(error.status()).isEqualTo(409);
                });
        verify(correctionRepository, never()).claimReview(any(), any(), any(), any(), any(), any(), any());
        verify(attendanceRecordRepository, never())
                .applyApprovedCorrection(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void rejectOnlyUpdatesCorrectionStatus() {
        AttendanceCorrection pending = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        AttendanceRecord existing = record(
                LocalDateTime.of(2026, 6, 15, 9, 0), LocalDateTime.of(2026, 6, 15, 18, 0));
        AttendanceCorrection rejected = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        rejected.setStatus(CorrectionStatus.REJECTED);

        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT))
                .thenReturn(Optional.of(pending), Optional.of(rejected));
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(existing));
        when(correctionRepository.claimReview(
                        eq("corr-1"), eq(TENANT), eq(CorrectionStatus.PENDING), any(), any(), any(), any()))
                .thenReturn(1);
        when(attendanceRecordRepository.updateCorrectionStatus(
                        eq("rec-1"), eq(TENANT), any(), any()))
                .thenReturn(1);

        AttendanceCorrectionDTO dto = service.reviewCorrection(
                reviewerCtx(), "corr-1", new CorrectionReviewRequest("reject", "No evidence"));

        verify(attendanceRecordRepository)
                .updateCorrectionStatus(
                        eq("rec-1"), eq(TENANT), eq(CorrectionStatus.REJECTED), any());
        verify(attendanceRecordRepository, never())
                .applyApprovedCorrection(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        assertThat(dto.status()).isEqualTo(CorrectionStatus.REJECTED);
    }

    @Test
    void selfReviewIsRejected() {
        AttendanceCorrection pending = pendingCorrection(LocalDateTime.of(2026, 6, 15, 9, 30), null);
        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.reviewCorrection(
                        employeeCtx(), "corr-1", new CorrectionReviewRequest("approve", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("own attendance correction");
        verify(correctionRepository, never()).claimReview(any(), any(), any(), any(), any(), any(), any());
    }

    // -------------------------------------------------- workflow producer (Wave T4)

    @SuppressWarnings("unchecked")
    private AttendanceCorrectionServiceImpl serviceWithWorkflow(WorkflowTriggerPort workflowPort) {
        ObjectProvider<WorkflowTriggerPort> provider = org.mockito.Mockito.mock(ObjectProvider.class);
        lenient().when(provider.getIfAvailable()).thenReturn(workflowPort);
        return new AttendanceCorrectionServiceImpl(
                correctionRepository,
                attendanceRecordRepository,
                shiftRepository,
                Clock.fixed(Instant.parse("2026-06-16T04:00:00Z"), ZoneId.of("UTC")),
                provider);
    }

    @Test
    void createFiresAttendanceCorrectionRequestedWorkflowEvent() {
        WorkflowTriggerPort workflowPort = org.mockito.Mockito.mock(WorkflowTriggerPort.class);
        AttendanceCorrectionServiceImpl wired = serviceWithWorkflow(workflowPort);
        AttendanceRecord existing = record(LocalDateTime.of(2026, 6, 15, 9, 30), null);
        when(attendanceRecordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.of(existing));
        when(correctionRepository.findFirstByTenantIdAndAttendanceIdAndStatus(
                        TENANT, "rec-1", CorrectionStatus.PENDING))
                .thenReturn(Optional.empty());
        when(attendanceRecordRepository.claimCorrectionPending(
                        eq("rec-1"), eq(TENANT), eq(CorrectionStatus.PENDING), any(), any()))
                .thenReturn(1);

        wired.createCorrection(
                employeeCtx(),
                new CorrectionCreateRequest(
                        "rec-1", null, LocalDateTime.of(2026, 6, 15, 18, 30), "Forgot to punch out"));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq(TENANT), eq("attendance.correction.requested"), payload.capture());
        assertThat(payload.getValue()).contains("\"correctionId\":\"corr-1\"");
        assertThat(payload.getValue()).contains("\"employeeId\":\"" + EMPLOYEE + "\"");
        assertThat(payload.getValue()).contains("\"date\":\"2026-06-15\"");
        assertThat(payload.getValue()).contains("\"status\":\"PENDING\"");
    }

    @Test
    void approveFiresAttendanceCorrectionDecidedWorkflowEvent() {
        WorkflowTriggerPort workflowPort = org.mockito.Mockito.mock(WorkflowTriggerPort.class);
        AttendanceCorrectionServiceImpl wired = serviceWithWorkflow(workflowPort);
        AttendanceCorrection pending = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        AttendanceRecord existing = record(
                LocalDateTime.of(2026, 6, 15, 9, 0), LocalDateTime.of(2026, 6, 15, 18, 0));
        AttendanceCorrection approved = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        approved.setStatus(CorrectionStatus.APPROVED);
        approved.setReviewerEmail("hr@example.com");

        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT))
                .thenReturn(Optional.of(pending), Optional.of(approved));
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(existing));
        when(correctionRepository.claimReview(
                        eq("corr-1"), eq(TENANT), eq(CorrectionStatus.PENDING), any(), any(), any(), any()))
                .thenReturn(1);
        when(attendanceRecordRepository.applyApprovedCorrection(
                        eq("rec-1"), eq(TENANT), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);

        wired.reviewCorrection(
                reviewerCtx(), "corr-1", new CorrectionReviewRequest("approve", "Looks right"));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq(TENANT), eq("attendance.correction.decided"), payload.capture());
        assertThat(payload.getValue()).contains("\"correctionId\":\"corr-1\"");
        assertThat(payload.getValue()).contains("\"employeeId\":\"" + EMPLOYEE + "\"");
        assertThat(payload.getValue()).contains("\"date\":\"2026-06-15\"");
        assertThat(payload.getValue()).contains("\"status\":\"APPROVED\"");
        assertThat(payload.getValue()).contains("\"requestedBy\":\"" + EMPLOYEE + "\"");
        assertThat(payload.getValue()).contains("\"reviewerEmail\":\"hr@example.com\"");
    }

    @Test
    void rejectFiresAttendanceCorrectionDecidedWorkflowEvent() {
        WorkflowTriggerPort workflowPort = org.mockito.Mockito.mock(WorkflowTriggerPort.class);
        AttendanceCorrectionServiceImpl wired = serviceWithWorkflow(workflowPort);
        AttendanceCorrection pending = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        AttendanceRecord existing = record(
                LocalDateTime.of(2026, 6, 15, 9, 0), LocalDateTime.of(2026, 6, 15, 18, 0));
        AttendanceCorrection rejected = pendingCorrection(
                LocalDateTime.of(2026, 6, 15, 9, 30), LocalDateTime.of(2026, 6, 15, 19, 30));
        rejected.setStatus(CorrectionStatus.REJECTED);
        rejected.setReviewerEmail("hr@example.com");

        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT))
                .thenReturn(Optional.of(pending), Optional.of(rejected));
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(existing));
        when(correctionRepository.claimReview(
                        eq("corr-1"), eq(TENANT), eq(CorrectionStatus.PENDING), any(), any(), any(), any()))
                .thenReturn(1);
        when(attendanceRecordRepository.updateCorrectionStatus(
                        eq("rec-1"), eq(TENANT), any(), any()))
                .thenReturn(1);

        wired.reviewCorrection(
                reviewerCtx(), "corr-1", new CorrectionReviewRequest("reject", "No evidence"));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq(TENANT), eq("attendance.correction.decided"), payload.capture());
        assertThat(payload.getValue()).contains("\"status\":\"REJECTED\"");
        assertThat(payload.getValue()).contains("\"reviewerEmail\":\"hr@example.com\"");
    }

    @Test
    void alreadyReviewedIsRejected() {
        AttendanceCorrection done = pendingCorrection(LocalDateTime.of(2026, 6, 15, 9, 30), null);
        done.setStatus(CorrectionStatus.APPROVED);
        when(correctionRepository.findByIdAndTenantId("corr-1", TENANT)).thenReturn(Optional.of(done));

        assertThatThrownBy(() -> service.reviewCorrection(
                        reviewerCtx(), "corr-1", new CorrectionReviewRequest("reject", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already been reviewed");
    }

    @Test
    void previewComputesLopDeltaAndWorkedMinutesWithoutWriting() {
        AttendanceRecord existing = record(LocalDateTime.of(2026, 6, 15, 9, 0), null);
        existing.setStatus(AttendanceStatus.ABSENT);
        when(attendanceRecordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.of(existing));

        CorrectionPreviewResponse preview = service.previewCorrection(
                employeeCtx(),
                new CorrectionPreviewRequest(
                        "rec-1", null, LocalDateTime.of(2026, 6, 15, 18, 30)));

        assertThat(preview.currentStatus()).isEqualTo("ABSENT");
        assertThat(preview.newStatus()).isEqualTo("PRESENT");
        // 09:00–18:30 = 570 raw minutes minus 60 break.
        assertThat(preview.newWorkedMinutes()).isEqualTo(510);
        assertThat(preview.expectedMinutes()).isEqualTo(480);
        assertThat(preview.currentLopDays()).isEqualByComparingTo("1.0");
        assertThat(preview.newLopDays()).isEqualByComparingTo("0");
        assertThat(preview.lopDelta()).isEqualByComparingTo("-1.0");
        assertThat(preview.shortfallMinutes()).isZero();
        verify(correctionRepository, never()).save(any());
        verify(attendanceRecordRepository, never()).claimCorrectionPending(any(), any(), any(), any(), any());
    }

    @Test
    void previewRejectsFuturePunchAndCheckOutBeforeCheckIn() {
        AttendanceRecord existing = record(LocalDateTime.of(2026, 6, 15, 9, 0), null);
        when(attendanceRecordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.previewCorrection(
                        employeeCtx(),
                        new CorrectionPreviewRequest(
                                "rec-1", null, LocalDateTime.of(2026, 6, 17, 10, 0))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("future");

        assertThatThrownBy(() -> service.previewCorrection(
                        employeeCtx(),
                        new CorrectionPreviewRequest(
                                "rec-1", LocalDateTime.of(2026, 6, 15, 18, 0),
                                LocalDateTime.of(2026, 6, 15, 10, 0))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must be after the check-in");
    }

    @Test
    void createCorrectionStoresEvidenceLink() {
        AttendanceRecord existing = record(LocalDateTime.of(2026, 6, 15, 9, 30), null);
        when(attendanceRecordRepository.findByIdAndTenantIdAndEmployeeId("rec-1", TENANT, EMPLOYEE))
                .thenReturn(Optional.of(existing));
        when(correctionRepository.findFirstByTenantIdAndAttendanceIdAndStatus(
                        TENANT, "rec-1", CorrectionStatus.PENDING))
                .thenReturn(Optional.empty());
        when(attendanceRecordRepository.claimCorrectionPending(
                        eq("rec-1"), eq(TENANT), eq(CorrectionStatus.PENDING), any(), any()))
                .thenReturn(1);

        AttendanceCorrectionDTO dto = service.createCorrection(
                employeeCtx(),
                new CorrectionCreateRequest(
                        "rec-1", null, LocalDateTime.of(2026, 6, 15, 18, 30), "Forgot to punch out",
                        "https://files.example.com/evidence/rec-1.png"));

        ArgumentCaptor<AttendanceCorrection> saved = ArgumentCaptor.forClass(AttendanceCorrection.class);
        verify(correctionRepository).save(saved.capture());
        assertThat(saved.getValue().getEvidenceUrl())
                .isEqualTo("https://files.example.com/evidence/rec-1.png");
        assertThat(dto.evidenceUrl()).isEqualTo("https://files.example.com/evidence/rec-1.png");
    }

    @Test
    void createCorrectionRejectsNonHttpEvidence() {
        assertThatThrownBy(() -> service.createCorrection(
                        employeeCtx(),
                        new CorrectionCreateRequest(
                                "rec-1", null, LocalDateTime.of(2026, 6, 15, 18, 30), "Forgot to punch out",
                                "javascript:alert(1)")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Evidence must be an http(s) link");
        verify(correctionRepository, never()).save(any());
    }
}
