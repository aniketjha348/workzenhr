package com.workzenhr.modules.lifecycle.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.infrastructure.ExitRecordRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import com.workzenhr.platform.tenant.SettlementPayslipExistencePort;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Wave T2 converse PAY-N04 guard: a bulk FINAL_SETTLEMENT payslip for the
 * LWD month (via {@link SettlementPayslipExistencePort}) blocks the
 * lifecycle settle with 409 and zero writes; an absent port (legacy
 * wiring) or a false answer (e.g. the settlement run was CANCELLED, which
 * the payroll adapter query excludes) keeps the legacy settle behaviour.
 */
class ExitServiceSettlementPayslipGuardTest {

    private static final LifecycleActorContext CTX =
            new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");

    private ExitRecordRepository exitRepository;
    private HrTaskRepository taskRepository;
    private SettlementPayslipExistencePort settlementPort;

    @BeforeEach
    void setUp() {
        exitRepository = mock(ExitRecordRepository.class);
        taskRepository = mock(HrTaskRepository.class);
        settlementPort = mock(SettlementPayslipExistencePort.class);
        when(exitRepository.save(any(ExitRecord.class))).thenAnswer(inv -> inv.getArgument(0));
        when(taskRepository.findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                "tenant-1", "exit-1")).thenReturn(List.of());
    }

    private ExitRecord record() {
        ExitRecord r = new ExitRecord();
        r.setId("exit-1");
        r.setTenantId("tenant-1");
        r.setEmployeeId("emp-1");
        r.setType("RESIGNATION");
        r.setNoticeDate("2026-01-01");
        r.setLastWorkingDate("2026-01-31");
        r.setStatus("INITIATED");
        r.setInitiatedBy("hr@example.com");
        r.setInitiatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(r));
        return r;
    }

    private ExitServiceImpl serviceWithPort(SettlementPayslipExistencePort port) {
        return new ExitServiceImpl(exitRepository, taskRepository,
                mock(HrTaskTemplateRepository.class), null, null, null, null, null, null,
                null, null, port);
    }

    @Test
    void settlementPayslipForLwdMonthBlocksSettle409WithZeroWrites() {
        ExitRecord record = record();
        when(settlementPort.hasSettlementPayslip("tenant-1", "emp-1", 2026, 1)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> serviceWithPort(settlementPort).settleExit(CTX, "exit-1",
                        new ExitSettleRequestDto(null, null, null, null)));

        assertEquals("SETTLEMENT_PAYSLIP_EXISTS_FOR_LWD_MONTH", ex.errorCode());
        assertEquals(409, ex.status());
        assertTrue(ex.getMessage().contains("FINAL_SETTLEMENT"));
        verify(settlementPort).hasSettlementPayslip("tenant-1", "emp-1", 2026, 1);
        verify(exitRepository, never()).save(any(ExitRecord.class));
        assertEquals("INITIATED", record.getStatus());
    }

    @Test
    void absentPortKeepsLegacySettleBehaviour() {
        record();

        ExitResponseDto response = serviceWithPort(null).settleExit(CTX, "exit-1",
                new ExitSettleRequestDto(null, null, null, null));

        assertEquals("SETTLED", response.exit().status());
        verify(exitRepository, org.mockito.Mockito.times(1)).save(any(ExitRecord.class));
    }

    @Test
    void noSettlementPayslipSettleProceeds() {
        // Port false is also the CANCELLED-settlement-run answer: the payroll
        // query excludes CANCELLED/REVERSED runs, so they never block here.
        record();
        when(settlementPort.hasSettlementPayslip("tenant-1", "emp-1", 2026, 1)).thenReturn(false);

        ExitResponseDto response = serviceWithPort(settlementPort).settleExit(CTX, "exit-1",
                new ExitSettleRequestDto(null, null, null, null));

        assertEquals("SETTLED", response.exit().status());
        verify(exitRepository, org.mockito.Mockito.times(1)).save(any(ExitRecord.class));
    }

    @Test
    void legacyThreeArgConstructorStillSettlesWithoutGuard() {
        record();
        ExitServiceImpl legacy = new ExitServiceImpl(exitRepository, taskRepository,
                mock(HrTaskTemplateRepository.class));
        // Silence unused-task-save warnings path: settle only needs task reads.
        when(taskRepository.save(any(HrTask.class))).thenAnswer(inv -> inv.getArgument(0));

        ExitResponseDto response = legacy.settleExit(CTX, "exit-1",
                new ExitSettleRequestDto(null, null, null, null));

        assertEquals("SETTLED", response.exit().status());
    }
}
