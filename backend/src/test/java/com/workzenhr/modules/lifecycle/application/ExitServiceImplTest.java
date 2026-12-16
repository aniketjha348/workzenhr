package com.workzenhr.modules.lifecycle.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.domain.HrTaskTemplate;
import com.workzenhr.modules.lifecycle.infrastructure.ExitRecordRepository;
import com.workzenhr.platform.tenant.ExitPayrollPort;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

class ExitServiceImplTest {

    private ExitRecordRepository exitRepository;
    private HrTaskRepository taskRepository;
    private HrTaskTemplateRepository templateRepository;
    private ExitServiceImpl service;

    private static LifecycleActorContext ctx() {
        return new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");
    }

    @BeforeEach
    void setUp() {
        exitRepository = mock(ExitRecordRepository.class);
        taskRepository = mock(HrTaskRepository.class);
        templateRepository = mock(HrTaskTemplateRepository.class);
        service = new ExitServiceImpl(exitRepository, taskRepository, templateRepository);
        when(exitRepository.save(any(ExitRecord.class))).thenAnswer(inv -> inv.getArgument(0));
        when(taskRepository.save(any(HrTask.class))).thenAnswer(inv -> inv.getArgument(0));
        // Default: no active exit, no templates.
        when(exitRepository.findFirstByTenantIdAndEmployeeIdAndStatusIn(
                eq("tenant-1"), any(), any())).thenReturn(Optional.empty());
        when(templateRepository.findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(
                "tenant-1", "EXIT")).thenReturn(List.of());
    }

    private static ExitRecord exitRecord(String id, String status) {
        ExitRecord r = new ExitRecord();
        r.setId(id);
        r.setTenantId("tenant-1");
        r.setEmployeeId("emp-1");
        r.setType("RESIGNATION");
        r.setReason("New opportunity");
        r.setNoticeDate("2026-01-01");
        r.setLastWorkingDate("2026-01-31");
        r.setStatus(status);
        r.setInitiatedBy("hr@example.com");
        r.setInitiatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return r;
    }

    private static HrTaskTemplate exitTemplate(String id, String title, int offsetDays) {
        HrTaskTemplate t = new HrTaskTemplate();
        t.setId(id);
        t.setTenantId("tenant-1");
        t.setKind("EXIT");
        t.setTitle(title);
        t.setCategory("IT");
        t.setOffsetDays(offsetDays);
        t.setActive(true);
        return t;
    }

    private static HrTask task(String id, String exitId, String status) {
        HrTask t = new HrTask();
        t.setId(id);
        t.setTenantId("tenant-1");
        t.setEmployeeId("emp-1");
        t.setExitRecordId(exitId);
        t.setKind("EXIT");
        t.setTitle("Task " + id);
        t.setCategory("HR");
        t.setStatus(status);
        t.setCreatedAt(Instant.now());
        return t;
    }

    // ------------------------------------------------------------------
    // Initiate
    // ------------------------------------------------------------------

    @Test
    void initiateCreatesRecordAndGeneratesExitTasksFromTemplates() {
        when(templateRepository.findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(
                "tenant-1", "EXIT"))
                .thenReturn(List.of(exitTemplate("tpl1", "Return laptop", -1),
                        exitTemplate("tpl2", "Exit interview", 0)));

        ExitResponseDto response = service.initiateExit(ctx(), new ExitInitiateRequestDto(
                "emp-1", "RESIGNATION", "New opportunity", "2026-01-01", "2026-01-31", null));

        assertEquals("INITIATED", response.exit().status());
        ArgumentCaptor<ExitRecord> exitCaptor = ArgumentCaptor.forClass(ExitRecord.class);
        verify(exitRepository).save(exitCaptor.capture());
        assertEquals("tenant-1", exitCaptor.getValue().getTenantId());
        assertEquals("hr@example.com", exitCaptor.getValue().getInitiatedBy());
        assertEquals(2, response.exit().taskCounts().total());
        assertEquals(0, response.exit().taskCounts().done());

        ArgumentCaptor<HrTask> taskCaptor = ArgumentCaptor.forClass(HrTask.class);
        verify(taskRepository, times(2)).save(taskCaptor.capture());
        // due = LWD + offsetDays (TS addDaysStr): 2026-01-31 - 1d, + 0d.
        assertEquals("2026-01-30", taskCaptor.getAllValues().get(0).getDueDate());
        assertEquals("2026-01-31", taskCaptor.getAllValues().get(1).getDueDate());
        assertEquals("EXIT", taskCaptor.getAllValues().get(0).getKind());
        assertEquals("tpl1", taskCaptor.getAllValues().get(0).getTemplateId());
    }

    @Test
    void initiateRejectsLwdBeforeNoticeDate() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.initiateExit(ctx(),
                new ExitInitiateRequestDto("emp-1", "RESIGNATION", "New opportunity",
                        "2026-02-01", "2026-01-31", null)));

        assertEquals(422, ex.status());
        verify(exitRepository, never()).save(any());
    }

    @Test
    void initiateRejectsWhenActiveExitExists() {
        when(exitRepository.findFirstByTenantIdAndEmployeeIdAndStatusIn(
                eq("tenant-1"), eq("emp-1"), any()))
                .thenReturn(Optional.of(exitRecord("exit-1", "INITIATED")));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.initiateExit(ctx(),
                new ExitInitiateRequestDto("emp-1", "RESIGNATION", "New opportunity",
                        "2026-01-01", "2026-01-31", null)));

        assertEquals("CONFLICT", ex.errorCode());
        assertEquals(409, ex.status());
        verify(exitRepository, never()).save(any());
    }

    // ------------------------------------------------------------------
    // List / detail
    // ------------------------------------------------------------------

    @Test
    void listComputesPerExitTaskCounts() {
        ExitRecord record = exitRecord("exit-1", "IN_PROGRESS");
        when(exitRepository.findByTenantIdOrderByInitiatedAtDesc(eq("tenant-1"), any(Pageable.class)))
                .thenReturn(List.of(record));
        when(taskRepository.findByTenantIdAndExitRecordIdInAndDeletedAtIsNull("tenant-1", List.of("exit-1")))
                .thenReturn(List.of(task("k1", "exit-1", "DONE"), task("k2", "exit-1", "PENDING"),
                        task("k3", "exit-1", "DONE")));

        ExitListResponseDto response = service.listExits(ctx());

        assertEquals(1, response.rows().size());
        assertEquals(3, response.rows().get(0).taskCounts().total());
        assertEquals(2, response.rows().get(0).taskCounts().done());
        // Employee join deferred — fields stay null, never fabricated.
        assertNull(response.rows().get(0).employeeName());
    }

    @Test
    void detailForUnsettledExitHasNullPreviewButListsTasks() {
        ExitRecord record = exitRecord("exit-1", "INITIATED");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));
        when(taskRepository.findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                "tenant-1", "exit-1"))
                .thenReturn(List.of(task("k1", "exit-1", "DONE")));

        ExitDetailResponseDto detail = service.getExitDetail(ctx(), "exit-1");

        assertNull(detail.preview());
        assertEquals(1, detail.tasks().size());
        assertEquals(1, detail.exit().taskCounts().done());
    }

    @Test
    void detailNotFound() {
        when(exitRepository.findByIdAndTenantId("missing", "tenant-1")).thenReturn(Optional.empty());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getExitDetail(ctx(), "missing"));
        assertEquals("NOT_FOUND", ex.errorCode());
    }

    // ------------------------------------------------------------------
    // Cancel
    // ------------------------------------------------------------------

    @Test
    void cancelSoftDeletesChecklistTasks() {
        ExitRecord record = exitRecord("exit-1", "IN_PROGRESS");
        HrTask checklist = task("k1", "exit-1", "PENDING");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));
        when(taskRepository.findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                "tenant-1", "exit-1")).thenReturn(List.of(checklist));

        ExitResponseDto response = service.cancelExit(ctx(), "exit-1",
                new ExitCancelRequestDto("CANCELLED", "Rescinded"));

        assertEquals("CANCELLED", response.exit().status());
        assertEquals("Rescinded", response.exit().notes());
        assertNotNull(checklist.getDeletedAt());
    }

    @Test
    void cancelSettledExitRejected() {
        ExitRecord record = exitRecord("exit-1", "SETTLED");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.cancelExit(ctx(), "exit-1",
                new ExitCancelRequestDto("CANCELLED", null)));

        assertEquals("CONFLICT", ex.errorCode());
        verify(exitRepository, never()).save(any());
    }

    // ------------------------------------------------------------------
    // Settle
    // ------------------------------------------------------------------

    @Test
    void settleHappyPathStampsSettledFieldsAndManualAmountsOnly() {
        ExitRecord record = exitRecord("exit-1", "INITIATED");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));
        when(taskRepository.findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                "tenant-1", "exit-1"))
                .thenReturn(List.of(task("k1", "exit-1", "DONE"), task("k2", "exit-1", "PENDING")));

        ExitResponseDto response = service.settleExit(ctx(), "exit-1",
                new ExitSettleRequestDto(new BigDecimal("5000"), new BigDecimal("1000"),
                        new BigDecimal("250.50"), "Paid via bank"));

        assertEquals("SETTLED", response.exit().status());
        assertNotNull(record.getSettledAt());
        assertEquals("hr@example.com", record.getSettledBy());
        assertEquals("Paid via bank", record.getNotes());
        // Settlement JSON: manual amounts verbatim; computed payroll/leave
        // components null (contracts pending) — never fabricated zeros/net.
        ExitSettlementDto settlement = response.exit().settlement();
        assertNotNull(settlement);
        assertEquals(new BigDecimal("5000"), settlement.otherCredits());
        assertEquals(new BigDecimal("1000"), settlement.recoveries());
        assertEquals(new BigDecimal("250.50"), settlement.statutoryDeductions());
        assertEquals("INR", settlement.currency());
        assertNull(settlement.earnedTillLwd());
        assertNull(settlement.leaveEncashment());
        assertNull(settlement.netPayable());
        assertEquals(2, response.exit().taskCounts().total());
        assertEquals(1, response.exit().taskCounts().done());
    }

    @Test
    void doubleSettleRejectedWithConflict() {
        ExitRecord record = exitRecord("exit-1", "INITIATED");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));
        when(taskRepository.findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                "tenant-1", "exit-1")).thenReturn(List.of());

        service.settleExit(ctx(), "exit-1", new ExitSettleRequestDto(null, null, null, null));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.settleExit(ctx(), "exit-1",
                new ExitSettleRequestDto(null, null, null, null)));

        assertEquals("CONFLICT", ex.errorCode());
        assertEquals(409, ex.status());
        assertTrue(ex.getMessage().contains("SETTLED"));
        // Second settle must not re-save.
        verify(exitRepository, times(1)).save(any());
    }

    @Test
    void settleCancelledExitRejected() {
        ExitRecord record = exitRecord("exit-1", "CANCELLED");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.settleExit(ctx(), "exit-1",
                new ExitSettleRequestDto(null, null, null, null)));

        assertEquals("CONFLICT", ex.errorCode());
        verify(exitRepository, never()).save(any());
    }

    // ------------------------------------------------------------------
    // Preview
    // ------------------------------------------------------------------

    @Test
    void previewForUnsettledExitWithoutSalaryRefusesHonestly() {
        // No payroll salary base and no employee fallback: computing a number
        // would fabricate a pay figure, so the preview refuses with 422 and a
        // message naming what is missing (not a "not implemented" placeholder).
        ExitRecord record = exitRecord("exit-1", "INITIATED");
        record.setLastWorkingDate("2026-03-15");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.previewSettlement(ctx(), "exit-1"));

        assertEquals(422, ex.status());
        assertTrue(ex.getMessage().contains("no salary base is known"));
    }

    @Test
    void previewComputesFromSalaryBasePortWhenAvailable() {
        ExitRecord record = exitRecord("exit-1", "INITIATED");
        record.setLastWorkingDate("2026-03-15");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));
        ExitPayrollPort payroll = mock(ExitPayrollPort.class);
        when(payroll.salaryBase("tenant-1", record.getEmployeeId(), "2026-03-15"))
                .thenReturn(Optional.of(new java.math.BigDecimal("31000")));
        ExitServiceImpl withPayroll = new ExitServiceImpl(exitRepository, mock(HrTaskRepository.class),
                mock(HrTaskTemplateRepository.class), null, payroll,
                null, null, null, null);

        ExitPreviewDto preview = withPayroll.previewSettlement(ctx(), "exit-1");

        // 31000 × 15 / 31 ≈ 15000 earned till last working day.
        assertEquals(new java.math.BigDecimal("15000"), preview.earnedTillLwd());
        assertEquals(new java.math.BigDecimal("31000"), preview.salaryBase());
    }

    @Test
    void previewForSettledExitServesStoredSettlementNumbers() {
        ExitRecord record = exitRecord("exit-1", "SETTLED");
        // TS-written JSON shape (all components present).
        record.setSettlement("{\"earnedTillLwd\":31000,\"leaveEncashment\":10333,\"encashedDays\":10,"
                + "\"otherCredits\":5000,\"recoveries\":1000,\"statutoryDeductions\":0,"
                + "\"netPayable\":45333,\"currency\":\"INR\"}");
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(record));

        ExitPreviewDto preview = service.previewSettlement(ctx(), "exit-1");

        assertEquals(new BigDecimal("31000"), preview.earnedTillLwd());
        assertEquals(new BigDecimal("10333"), preview.leaveEncashment());
        assertEquals(new BigDecimal("45333"), preview.netPayable());
        assertEquals(new BigDecimal("5000"), preview.otherCredits());
        // Not stored in the settlement breakdown — stay null (deferred).
        assertNull(preview.salaryBase());
        assertNull(preview.unreturnedAssetCount());
    }
}
