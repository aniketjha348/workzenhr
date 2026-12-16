package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.modules.lifecycle.infrastructure.ExitRecordRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import com.workzenhr.platform.tenant.AssetCustodyPort;
import com.workzenhr.platform.tenant.EmployeeExitPort;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.ExitEmployeeFacts;
import com.workzenhr.platform.tenant.ExitPayrollPort;
import com.workzenhr.platform.tenant.LeaveEncashmentPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Full-and-final settlement business logic (TS {@code computeExitNumbers} +
 * initiate/cancel/settle side effects) with the foundation ports wired.
 */
class ExitSettlementFlowTest {

    private static final LifecycleActorContext CTX =
            new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");

    private ExitRecordRepository exitRepository;
    private HrTaskRepository taskRepository;
    private HrTaskTemplateRepository templateRepository;
    private EmployeeExitPort employeeExitPort;
    private ExitPayrollPort payrollPort;
    private LeaveEncashmentPort leavePort;
    private AssetCustodyPort assetPort;
    private EmployeeNotificationPort notificationPort;
    private TenantAuditPort auditPort;
    private ExitServiceImpl service;

    @BeforeEach
    void setUp() {
        exitRepository = mock(ExitRecordRepository.class);
        taskRepository = mock(HrTaskRepository.class);
        templateRepository = mock(HrTaskTemplateRepository.class);
        employeeExitPort = mock(EmployeeExitPort.class);
        payrollPort = mock(ExitPayrollPort.class);
        leavePort = mock(LeaveEncashmentPort.class);
        assetPort = mock(AssetCustodyPort.class);
        notificationPort = mock(EmployeeNotificationPort.class);
        auditPort = mock(TenantAuditPort.class);
        service = new ExitServiceImpl(exitRepository, taskRepository, templateRepository,
                employeeExitPort, payrollPort, leavePort, assetPort, notificationPort, auditPort);
        when(exitRepository.save(any(ExitRecord.class))).thenAnswer(inv -> {
            ExitRecord saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("exit-1");
            }
            return saved;
        });
        when(templateRepository.findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(anyString(), anyString()))
                .thenReturn(List.of());
        when(taskRepository.findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(anyString(), anyString()))
                .thenReturn(List.of());
    }

    private static ExitEmployeeFacts facts(String status) {
        return new ExitEmployeeFacts("emp-1", "Asha Rao", "EMP-0001", status, 3,
                Instant.parse("2026-05-01T00:00:00Z"), new BigDecimal("40000.00"),
                "Engineer", "Engineering", "2025-01-01");
    }

    private static ExitRecord record(String status, String lastWorkingDate) {
        ExitRecord record = new ExitRecord();
        record.setId("exit-1");
        record.setTenantId("tenant-1");
        record.setEmployeeId("emp-1");
        record.setType("RESIGNATION");
        record.setNoticeDate("2026-06-01");
        record.setLastWorkingDate(lastWorkingDate);
        record.setStatus(status);
        record.setInitiatedBy("hr@example.com");
        record.setInitiatedAt(Instant.now());
        return record;
    }

    private void stubRecord(ExitRecord record) {
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));
    }

    // ---- initiate ----------------------------------------------------------

    @Test
    void initiateMarksNoticePeriodGeneratesTasksNotifiesAndAudits() {
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(facts("ACTIVE")));
        when(exitRepository.findFirstByTenantIdAndEmployeeIdAndStatusIn(eq("tenant-1"), eq("emp-1"), any()))
                .thenReturn(Optional.empty());

        ExitResponseDto response = service.initiateExit(CTX,
                new ExitInitiateRequestDto("emp-1", "RESIGNATION", "Better offer",
                        "2026-06-01", "2026-07-31", null));

        assertNotNull(response.exit());
        assertEquals("INITIATED", response.exit().status());
        assertEquals("Asha Rao", response.exit().employeeName());
        assertEquals("EMP-0001", response.exit().employeeCode());
        verify(employeeExitPort).markNoticePeriod("tenant-1", "emp-1", "2026-07-31");
        verify(employeeExitPort).appendEvent(eq("tenant-1"), eq("emp-1"), eq("EXIT"), anyString(), eq("hr@example.com"));
        ArgumentCaptor<EmployeeNotification> notification = ArgumentCaptor.forClass(EmployeeNotification.class);
        verify(notificationPort).notifyEmployee(notification.capture());
        assertEquals("Exit process initiated", notification.getValue().title());
        verify(auditPort).write(eq("tenant-1"), eq("hr@example.com"), eq("HR_ADMIN"),
                eq("lifecycle.exit.initiated"), eq("EXIT_RECORD"), anyString(), anyString(), anyString());
    }

    @Test
    void initiateRejectsAnExitedOrUnknownEmployee() {
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(facts("EXITED")));
        BusinessException exited = assertThrows(BusinessException.class, () -> service.initiateExit(CTX,
                new ExitInitiateRequestDto("emp-1", "RESIGNATION", null, "2026-06-01", "2026-07-31", null)));
        assertEquals(422, exited.status());
        assertEquals("EMPLOYEE_EXITED", exited.errorCode());

        when(employeeExitPort.findEmployee("tenant-1", "emp-2")).thenReturn(Optional.empty());
        BusinessException missing = assertThrows(BusinessException.class, () -> service.initiateExit(CTX,
                new ExitInitiateRequestDto("emp-2", "RESIGNATION", null, "2026-06-01", "2026-07-31", null)));
        assertEquals(404, missing.status());
        verify(exitRepository, never()).save(any());
    }

    // ---- cancel ------------------------------------------------------------

    @Test
    void cancelRestoresPreExitStatusAndSoftDeletesChecklist() {
        ExitRecord record = record("INITIATED", "2026-07-31");
        stubRecord(record);
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(facts("NOTICE_PERIOD")));

        ExitResponseDto response = service.cancelExit(CTX, "exit-1", new ExitCancelRequestDto("CANCELLED", "changed mind"));

        assertEquals("CANCELLED", response.exit().status());
        // facts carry a confirmation timestamp -> ACTIVE (PROBATION only when never confirmed)
        verify(employeeExitPort).restoreAfterCancel("tenant-1", "emp-1", "ACTIVE");
        verify(employeeExitPort).appendEvent(eq("tenant-1"), eq("emp-1"), eq("STATUS_CHANGE"), anyString(), anyString());
        verify(auditPort).write(eq("tenant-1"), any(), any(), eq("lifecycle.exit.cancelled"),
                eq("EXIT_RECORD"), eq("exit-1"), anyString(), anyString());
    }

    @Test
    void cancelRestoresProbationWhenConfirmationNeverHappened() {
        ExitRecord record = record("INITIATED", "2026-07-31");
        stubRecord(record);
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(
                new ExitEmployeeFacts("emp-1", "Asha", "EMP-1", "NOTICE_PERIOD", 6, null,
                        null, null, null, null)));

        service.cancelExit(CTX, "exit-1", new ExitCancelRequestDto("CANCELLED", null));

        verify(employeeExitPort).restoreAfterCancel("tenant-1", "emp-1", "PROBATION");
    }

    // ---- settle ------------------------------------------------------------

    @Test
    void settleComputesEarnedTillLwdAndLeaveEncashmentFromRealData() {
        ExitRecord record = record("INITIATED", "2026-07-15"); // 15 of 31 days
        stubRecord(record);
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(facts("NOTICE_PERIOD")));
        when(payrollPort.salaryBase("tenant-1", "emp-1", "2026-07-15"))
                .thenReturn(Optional.of(new BigDecimal("60000.00")));
        when(leavePort.encashableDays("tenant-1", "emp-1", "2026-07-15"))
                .thenReturn(new BigDecimal("6"));
        when(assetPort.unreturnedAssignmentCount("tenant-1", "emp-1")).thenReturn(2L);
        when(payrollPort.hasPayslipForMonth("tenant-1", "emp-1", 2026, 7)).thenReturn(false);
        when(employeeExitPort.markExited("tenant-1", "emp-1", "2026-07-15")).thenReturn(true);

        ExitResponseDto response = service.settleExit(CTX, "exit-1",
                new ExitSettleRequestDto(new BigDecimal("5000"), new BigDecimal("1000"),
                        new BigDecimal("2000"), "cleared"));

        assertEquals("SETTLED", response.exit().status());
        // earned = round(60000 * 15 / 31) = 29032 ; leave = round(6 * 60000 / 30) = 12000
        // net = 29032 + 12000 + 5000 - 1000 - 2000 = 43032
        assertEquals(new BigDecimal("29032"), response.exit().settlement().earnedTillLwd());
        assertEquals(new BigDecimal("12000"), response.exit().settlement().leaveEncashment());
        assertEquals(new BigDecimal("6"), response.exit().settlement().encashedDays());
        assertEquals(new BigDecimal("43032"), response.exit().settlement().netPayable());
        assertEquals("INR", response.exit().settlement().currency());

        verify(employeeExitPort).markExited("tenant-1", "emp-1", "2026-07-15");
        verify(employeeExitPort).appendEvent(eq("tenant-1"), eq("emp-1"), eq("EXIT"),
                org.mockito.ArgumentMatchers.contains("net payable"), eq("hr@example.com"));
        verify(notificationPort).notifyEmployee(any());
        verify(auditPort).write(eq("tenant-1"), eq("hr@example.com"), eq("HR_ADMIN"),
                eq("lifecycle.exit.settled"), eq("EXIT_RECORD"), eq("exit-1"), anyString(), anyString());
    }

    @Test
    void settleFallsBackToTheEmployeeMonthlySalaryWhenNoStructureExists() {
        ExitRecord record = record("INITIATED", "2026-07-15");
        stubRecord(record);
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(facts("NOTICE_PERIOD")));
        when(payrollPort.salaryBase("tenant-1", "emp-1", "2026-07-15")).thenReturn(Optional.empty());
        when(leavePort.encashableDays(any(), any(), any())).thenReturn(BigDecimal.ZERO);
        when(employeeExitPort.markExited("tenant-1", "emp-1", "2026-07-15")).thenReturn(true);

        ExitResponseDto response = service.settleExit(CTX, "exit-1", new ExitSettleRequestDto(null, null, null, null));

        // facts salaryMonthly 40000 -> earned round(40000*15/31)=19355, leave 0
        assertEquals(new BigDecimal("19355"), response.exit().settlement().earnedTillLwd());
        assertEquals(BigDecimal.ZERO, response.exit().settlement().leaveEncashment());
        assertEquals(new BigDecimal("19355"), response.exit().settlement().netPayable());
    }

    @Test
    void settleIsBlockedByThePayN04DoublePayGuard() {
        ExitRecord record = record("INITIATED", "2026-07-15");
        stubRecord(record);
        when(payrollPort.hasPayslipForMonth("tenant-1", "emp-1", 2026, 7)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.settleExit(
                CTX, "exit-1", new ExitSettleRequestDto(null, null, null, null)));

        assertEquals(409, ex.status());
        assertEquals("PAYSLIP_EXISTS_FOR_LWD_MONTH", ex.errorCode());
        assertEquals("INITIATED", record.getStatus());
        verify(payrollPort, never()).salaryBase(any(), any(), any());
    }

    @Test
    void settledExitCannotBeReSettled() {
        stubRecord(record("SETTLED", "2026-07-15"));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.settleExit(
                CTX, "exit-1", new ExitSettleRequestDto(null, null, null, null)));

        assertEquals(409, ex.status());
        verify(payrollPort, never()).hasPayslipForMonth(any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt());
    }

    // ---- preview -----------------------------------------------------------

    @Test
    void previewForALiveExitComputesEveryComponent() {
        ExitRecord record = record("INITIATED", "2026-07-15");
        stubRecord(record);
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(facts("NOTICE_PERIOD")));
        when(payrollPort.salaryBase(any(), any(), any())).thenReturn(Optional.of(new BigDecimal("60000")));
        when(leavePort.encashableDays(any(), any(), any())).thenReturn(new BigDecimal("3"));
        when(assetPort.unreturnedAssignmentCount("tenant-1", "emp-1")).thenReturn(1L);

        ExitPreviewDto preview = service.previewSettlement(CTX, "exit-1");

        assertEquals(new BigDecimal("60000"), preview.salaryBase());
        assertEquals(new BigDecimal("29032"), preview.earnedTillLwd());
        assertEquals(new BigDecimal("6000"), preview.leaveEncashment());
        assertEquals(new BigDecimal("3"), preview.encashedDays());
        assertEquals(1, preview.unreturnedAssetCount());
        assertEquals(new BigDecimal("35032"), preview.netPayable());
    }

    @Test
    void previewForASettledExitServesTheStoredNumbers() {
        ExitRecord record = record("SETTLED", "2026-07-15");
        record.setSettlement("{\"earnedTillLwd\":1000,\"leaveEncashment\":500,\"encashedDays\":2,"
                + "\"otherCredits\":0,\"recoveries\":100,\"statutoryDeductions\":0,\"netPayable\":1400,"
                + "\"currency\":\"INR\"}");
        stubRecord(record);

        ExitPreviewDto preview = service.previewSettlement(CTX, "exit-1");

        assertNull(preview.salaryBase());
        assertNull(preview.unreturnedAssetCount());
        assertEquals(new BigDecimal("1000"), preview.earnedTillLwd());
        assertEquals(new BigDecimal("1400"), preview.netPayable());
        // stored preview never recomputes against live payroll data
        verifyNoPortReads();
    }

    @Test
    void detailEmbedsAComputedPreviewForALiveExit() {
        ExitRecord record = record("INITIATED", "2026-07-15");
        stubRecord(record);
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(facts("NOTICE_PERIOD")));
        when(payrollPort.salaryBase(any(), any(), any())).thenReturn(Optional.of(new BigDecimal("31000")));
        when(leavePort.encashableDays(any(), any(), any())).thenReturn(BigDecimal.ZERO);

        ExitDetailResponseDto detail = service.getExitDetail(CTX, "exit-1");

        assertNotNull(detail.preview());
        assertEquals(new BigDecimal("15000"), detail.preview().earnedTillLwd()); // 31000*15/31 = 15000
        assertEquals("Asha Rao", detail.exit().employeeName());
    }

    @Test
    void settleJsonRoundTripsThroughThePortFreeParser() {
        ExitSettlementDto dto = new ExitSettlementDto(new BigDecimal("1234.50"), new BigDecimal("600"),
                new BigDecimal("3"), BigDecimal.ZERO, new BigDecimal("100"), new BigDecimal("50"),
                new BigDecimal("1684.50"), "INR");

        ExitSettlementDto parsed = ExitServiceImpl.parseSettlement(ExitServiceImpl.toSettlementJson(dto));

        assertEquals(dto.earnedTillLwd(), parsed.earnedTillLwd());
        assertEquals(dto.leaveEncashment(), parsed.leaveEncashment());
        assertEquals(dto.encashedDays(), parsed.encashedDays());
        assertEquals(dto.netPayable(), parsed.netPayable());
        assertEquals("INR", parsed.currency());
    }

    @Test
    void exitTypeLabelsMatchTheTsLabels() {
        assertEquals("Resignation", ExitServiceImpl.exitTypeLabel("RESIGNATION"));
        assertEquals("Termination", ExitServiceImpl.exitTypeLabel("TERMINATION"));
        assertEquals("CUSTOM", ExitServiceImpl.exitTypeLabel("CUSTOM"));
    }

    private void verifyNoPortReads() {
        verify(payrollPort, never()).salaryBase(any(), any(), any());
        verify(leavePort, never()).encashableDays(any(), any(), any());
        verify(assetPort, never()).unreturnedAssignmentCount(any(), any());
        verify(payrollPort, times(0)).hasPayslipForMonth(any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }
}
