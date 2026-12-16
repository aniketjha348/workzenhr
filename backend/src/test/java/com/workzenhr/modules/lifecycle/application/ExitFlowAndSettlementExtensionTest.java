package com.workzenhr.modules.lifecycle.application;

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

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.domain.ExitFlowConfig;
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.domain.HrTaskTemplate;
import com.workzenhr.modules.lifecycle.infrastructure.ExitFlowConfigRepository;
import com.workzenhr.modules.lifecycle.infrastructure.ExitRecordRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import com.workzenhr.platform.tenant.AssetCustodyPort;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeeExitPort;
import com.workzenhr.platform.tenant.ExitEmployeeFacts;
import com.workzenhr.platform.tenant.ExitPayrollPort;
import com.workzenhr.platform.tenant.ExpenseSettlementPort;
import com.workzenhr.platform.tenant.LeaveEncashmentPort;
import com.workzenhr.platform.tenant.LoanAdvancePort;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * V14 exit extensions: per-type flow seeding, template snapshot seeding,
 * FnF manual lines + LOP port computation + unavailable reasons, JSON round-trip.
 */
class ExitFlowAndSettlementExtensionTest {

    private static final LifecycleActorContext CTX =
            new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");

    private ExitRecordRepository exitRepository;
    private HrTaskRepository taskRepository;
    private HrTaskTemplateRepository templateRepository;
    private ExitFlowConfigRepository flowRepository;
    private EmployeeExitPort employeeExitPort;
    private ExitPayrollPort payrollPort;
    private LeaveEncashmentPort leavePort;
    private ExitServiceImpl service;

    @BeforeEach
    void setUp() {
        exitRepository = mock(ExitRecordRepository.class);
        taskRepository = mock(HrTaskRepository.class);
        templateRepository = mock(HrTaskTemplateRepository.class);
        flowRepository = mock(ExitFlowConfigRepository.class);
        employeeExitPort = mock(EmployeeExitPort.class);
        payrollPort = mock(ExitPayrollPort.class);
        leavePort = mock(LeaveEncashmentPort.class);
        service = new ExitServiceImpl(exitRepository, taskRepository, templateRepository,
                employeeExitPort, payrollPort, leavePort, mock(AssetCustodyPort.class), null, null,
                flowRepository, (AttendanceLopPort) null);
        when(exitRepository.save(any(ExitRecord.class))).thenAnswer(inv -> {
            ExitRecord r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId("exit-1");
            }
            return r;
        });
        when(taskRepository.save(any(HrTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(templateRepository.findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(
                anyString(), anyString())).thenReturn(List.of());
        when(flowRepository.findByTenantIdAndExitTypeAndIsActiveTrueAndDeletedAtIsNull(
                anyString(), anyString())).thenReturn(List.of());
        when(employeeExitPort.findEmployee("tenant-1", "emp-1")).thenReturn(Optional.of(
                new ExitEmployeeFacts("emp-1", "Asha Rao", "EMP-0001", "ACTIVE", 3,
                        Instant.parse("2026-05-01T00:00:00Z"), new BigDecimal("40000"),
                        "Engineer", "Engineering", "2025-01-01")));
        when(exitRepository.findFirstByTenantIdAndEmployeeIdAndStatusIn(eq("tenant-1"), eq("emp-1"), any()))
                .thenReturn(Optional.empty());
    }

    private static ExitFlowConfig flow(String id, String type, boolean active, String steps) {
        ExitFlowConfig f = new ExitFlowConfig();
        f.setId(id);
        f.setTenantId("tenant-1");
        f.setExitType(type);
        f.setName("Flow " + id);
        f.setClearanceSteps(steps);
        f.setIsActive(active);
        return f;
    }

    private static final String STEPS = "[{\"title\":\"IT clearance\",\"category\":\"IT\","
            + "\"offsetDays\":-2,\"assigneeEmail\":\"it@example.com\",\"remindBeforeDays\":1},"
            + "{\"title\":\"Finance clearance\",\"category\":\"FINANCE\",\"offsetDays\":0,\"mandatory\":false}]";

    @Test
    void initiateByExplicitFlowSeedsClearanceStepsAndSkipsTemplates() {
        when(flowRepository.findByIdAndTenantIdAndDeletedAtIsNull("flow-1", "tenant-1"))
                .thenReturn(Optional.of(flow("flow-1", "RESIGNATION", true, STEPS)));

        ExitResponseDto response = service.initiateExit(CTX, new ExitInitiateRequestDto(
                "emp-1", "RESIGNATION", "Better offer", "2026-06-01", "2026-07-31", null, "flow-1"));

        assertEquals("flow-1", response.exit().flowId());
        assertEquals(2, response.exit().taskCounts().total());
        verify(templateRepository, never())
                .findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(anyString(), anyString());
        ArgumentCaptor<HrTask> captor = ArgumentCaptor.forClass(HrTask.class);
        verify(taskRepository, times(2)).save(captor.capture());
        HrTask first = captor.getAllValues().get(0);
        assertEquals("EXIT", first.getKind());
        assertEquals("IT clearance", first.getTitle());
        assertEquals("IT", first.getCategory());
        assertEquals("it@example.com", first.getAssigneeEmail());
        assertEquals(Boolean.TRUE, first.getMandatory()); // flow steps default mandatory
        assertEquals(1, first.getRemindBeforeDays());
        assertEquals("2026-07-29", first.getDueDate()); // LWD - 2d
        assertNull(first.getTemplateId());
        HrTask second = captor.getAllValues().get(1);
        assertEquals("Finance clearance", second.getTitle());
        assertEquals(Boolean.FALSE, second.getMandatory());
        assertEquals("2026-07-31", second.getDueDate());
    }

    @Test
    void initiateAutoResolvesTheActiveFlowForTheTypeWhenFlowIdOmitted() {
        when(flowRepository.findByTenantIdAndExitTypeAndIsActiveTrueAndDeletedAtIsNull(
                "tenant-1", "TERMINATION"))
                .thenReturn(List.of(flow("flow-t", "TERMINATION", true, STEPS)));

        ExitResponseDto response = service.initiateExit(CTX, new ExitInitiateRequestDto(
                "emp-1", "TERMINATION", "Misconduct", "2026-06-01", "2026-06-30", null));

        assertEquals("flow-t", response.exit().flowId());
        assertEquals(2, response.exit().taskCounts().total());
    }

    @Test
    void explicitFlowTypeMismatchAndInactiveRefused() {
        when(flowRepository.findByIdAndTenantIdAndDeletedAtIsNull("flow-x", "tenant-1"))
                .thenReturn(Optional.of(flow("flow-x", "TERMINATION", true, STEPS)));
        BusinessException mismatch = assertThrows(BusinessException.class, () -> service.initiateExit(CTX,
                new ExitInitiateRequestDto("emp-1", "RESIGNATION", "r", "2026-06-01", "2026-07-31", null, "flow-x")));
        assertEquals(422, mismatch.status());
        verify(exitRepository, never()).save(any());

        when(flowRepository.findByIdAndTenantIdAndDeletedAtIsNull("flow-y", "tenant-1"))
                .thenReturn(Optional.of(flow("flow-y", "RESIGNATION", false, STEPS)));
        BusinessException inactive = assertThrows(BusinessException.class, () -> service.initiateExit(CTX,
                new ExitInitiateRequestDto("emp-1", "RESIGNATION", "r", "2026-06-01", "2026-07-31", null, "flow-y")));
        assertEquals(422, inactive.status());
    }

    @Test
    void parseClearanceStepsParsesFieldsDefaultsMandatorySkipsTitleless() {
        List<ExitServiceImpl.FlowStep> steps = ExitServiceImpl.parseClearanceSteps(
                "[{\"title\":\"A\",\"offsetDays\":-1},{\"category\":\"IT\"},{\"title\":\"B\",\"mandatory\":false}]");
        assertEquals(2, steps.size());
        assertEquals("A", steps.get(0).title());
        assertEquals(-1, steps.get(0).offsetDays());
        assertEquals(Boolean.TRUE, steps.get(0).mandatory());
        assertEquals(Boolean.FALSE, steps.get(1).mandatory());
        assertTrue(ExitServiceImpl.parseClearanceSteps("not json").isEmpty());
    }

    @Test
    void templateSeedingSnapshotsVersionMandatoryReminderAndDependency() {
        ExitServiceImpl legacy = new ExitServiceImpl(exitRepository, taskRepository, templateRepository);
        HrTaskTemplate t0 = template("tpl-0", "First", 0, 1, false, null, null);
        HrTaskTemplate t1 = template("tpl-1", "Second", 2, 3, true, 4, "tpl-0");
        when(templateRepository.findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(
                "tenant-1", "EXIT")).thenReturn(List.of(t0, t1));
        AtomicLong seq = new AtomicLong();
        when(taskRepository.save(any(HrTask.class))).thenAnswer(inv -> {
            HrTask t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId("task-" + seq.incrementAndGet());
            }
            return t;
        });

        ExitResponseDto response = legacy.initiateExit(CTX, new ExitInitiateRequestDto(
                "emp-1", "RESIGNATION", "r", "2026-06-01", "2026-07-31", null));

        assertNull(response.exit().flowId());
        ArgumentCaptor<HrTask> captor = ArgumentCaptor.forClass(HrTask.class);
        verify(taskRepository, times(2)).save(captor.capture());
        HrTask second = captor.getAllValues().get(1);
        assertEquals(3, second.getTemplateVersionNo());
        assertEquals(Boolean.TRUE, second.getMandatory());
        assertEquals(4, second.getRemindBeforeDays());
        assertEquals(captor.getAllValues().get(0).getId(), second.getDependsOnTaskId());
    }

    private static HrTaskTemplate template(String id, String title, int offset, int version,
                                           boolean mandatory, Integer remind, String dependsOn) {
        HrTaskTemplate t = new HrTaskTemplate();
        t.setId(id);
        t.setTenantId("tenant-1");
        t.setKind("EXIT");
        t.setTitle(title);
        t.setCategory("HR");
        t.setOffsetDays(offset);
        t.setActive(true);
        t.setVersionNo(version);
        t.setMandatory(mandatory);
        t.setRemindBeforeDays(remind);
        t.setDependsOnTemplateId(dependsOn);
        return t;
    }

    private ExitRecord record(String status, String lwd) {
        ExitRecord r = new ExitRecord();
        r.setId("exit-1");
        r.setTenantId("tenant-1");
        r.setEmployeeId("emp-1");
        r.setType("RESIGNATION");
        r.setReason("r");
        r.setNoticeDate("2026-06-01");
        r.setLastWorkingDate(lwd);
        r.setStatus(status);
        r.setInitiatedBy("hr@example.com");
        r.setInitiatedAt(Instant.now());
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void settleWithManualV14LinesFeedsNetAndUnavailableOnlyForMissingSources() {
        record("INITIATED", "2026-07-15");
        when(payrollPort.salaryBase("tenant-1", "emp-1", "2026-07-15"))
                .thenReturn(Optional.of(new BigDecimal("60000.00")));
        when(leavePort.encashableDays("tenant-1", "emp-1", "2026-07-15")).thenReturn(new BigDecimal("6"));

        ExitResponseDto response = service.settleExit(CTX, "exit-1", new ExitSettleRequestDto(
                new BigDecimal("5000"), new BigDecimal("1000"), new BigDecimal("2000"), "cleared",
                new BigDecimal("3000"), new BigDecimal("9000"), new BigDecimal("1500"), new BigDecimal("500")));

        ExitSettlementDto s = response.exit().settlement();
        // earned 29032 + leave 12000 + other 5000 + notice 3000 + gratuity 9000 + reimb 1500
        // - recoveries 1000 - statutory 2000 - advances 500 = 56032 (LOP port absent => no deduction)
        assertEquals(new BigDecimal("56032"), s.netPayable());
        assertEquals(new BigDecimal("3000"), s.noticePayAmount());
        assertEquals(new BigDecimal("9000"), s.gratuityAmount());
        assertEquals(new BigDecimal("1500"), s.reimbursementTotal());
        assertEquals(new BigDecimal("500"), s.advancesRecovered());
        assertEquals(new BigDecimal("0"), s.lopDays());
        assertNotNull(s.unavailableReasons());
        assertTrue(s.unavailableReasons().contains("lopDays"));
        assertTrue(!s.unavailableReasons().contains("noticePayAmount"));
        assertTrue(!s.unavailableReasons().contains("gratuityAmount"));
    }

    @Test
    void settleWithoutManualLinesStoresExplicitZerosWithNamedReasons() {
        record("INITIATED", "2026-07-15");
        when(payrollPort.salaryBase(anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(new BigDecimal("31000")));
        when(leavePort.encashableDays(anyString(), anyString(), anyString())).thenReturn(BigDecimal.ZERO);

        ExitResponseDto response = service.settleExit(CTX, "exit-1",
                new ExitSettleRequestDto(null, null, null, null));

        ExitSettlementDto s = response.exit().settlement();
        assertEquals(new BigDecimal("15000"), s.earnedTillLwd());
        assertEquals(new BigDecimal("15000"), s.netPayable()); // zeros do not move the net
        assertEquals(BigDecimal.ZERO, s.noticePayAmount());
        assertEquals(BigDecimal.ZERO, s.gratuityAmount());
        assertEquals(BigDecimal.ZERO, s.reimbursementTotal());
        assertEquals(BigDecimal.ZERO, s.advancesRecovered());
        assertTrue(s.unavailableReasons().contains("noticePayAmount"));
        assertTrue(s.unavailableReasons().contains("gratuityAmount"));
        assertTrue(s.unavailableReasons().contains("reimbursementTotal"));
        assertTrue(s.unavailableReasons().contains("advancesRecovered"));
        assertTrue(s.unavailableReasons().contains("lopDays"));
    }

    @Test
    void previewWithLopPortComputesLopDaysAndDeductsFromNet() {
        AttendanceLopPort lopPort = mock(AttendanceLopPort.class);
        when(lopPort.lopDaysByEmployee(eq("tenant-1"), eq(LocalDate.of(2026, 7, 1)),
                eq(LocalDate.of(2026, 7, 15))))
                .thenReturn(Map.of("emp-1", new BigDecimal("2")));
        ExitServiceImpl withLop = new ExitServiceImpl(exitRepository, taskRepository, templateRepository,
                employeeExitPort, payrollPort, leavePort, null, null, null, flowRepository, lopPort);
        record("INITIATED", "2026-07-15");
        when(payrollPort.salaryBase(anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(new BigDecimal("31000")));
        when(leavePort.encashableDays(anyString(), anyString(), anyString())).thenReturn(BigDecimal.ZERO);

        ExitPreviewDto preview = withLop.previewSettlement(CTX, "exit-1");

        // earned = 31000*15/31 = 15000; LOP deduction = 2*31000/31 = 2000; net = 13000
        assertEquals(new BigDecimal("2"), preview.lopDays());
        assertEquals(new BigDecimal("13000"), preview.netPayable());
        assertTrue(!preview.unavailableReasons().contains("lopDays"));
        assertTrue(preview.unavailableReasons().contains("noticePayAmount"));
    }

    @Test
    void previewUsesWiredExpenseAndLoanPortsAndClearsTheirReasons() {
        ExpenseSettlementPort expensePort = mock(ExpenseSettlementPort.class);
        LoanAdvancePort loanPort = mock(LoanAdvancePort.class);
        when(expensePort.outstandingReimbursement("tenant-1", "emp-1"))
                .thenReturn(new BigDecimal("1500"));
        when(loanPort.outstandingAdvances("tenant-1", "emp-1"))
                .thenReturn(new BigDecimal("500"));
        service.setExpenseSettlementPort(expensePort);
        service.setLoanAdvancePort(loanPort);
        record("INITIATED", "2026-07-15");
        when(payrollPort.salaryBase(anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(new BigDecimal("31000")));
        when(leavePort.encashableDays(anyString(), anyString(), anyString())).thenReturn(BigDecimal.ZERO);

        ExitPreviewDto preview = service.previewSettlement(CTX, "exit-1");

        // earned 31000*15/31 = 15000; +1500 reimbursement; -500 advance recovered
        assertEquals(new BigDecimal("1500"), preview.reimbursementTotal());
        assertEquals(new BigDecimal("500"), preview.advancesRecovered());
        assertEquals(new BigDecimal("16000"), preview.netPayable());
        assertTrue(!preview.unavailableReasons().contains("reimbursementTotal"));
        assertTrue(!preview.unavailableReasons().contains("advancesRecovered"));
        assertTrue(preview.unavailableReasons().contains("noticePayAmount"));
    }

    @Test
    void settleFallsBackToPortsWhenBodyLineMissingButExplicitBodyLineWins() {
        ExpenseSettlementPort expensePort = mock(ExpenseSettlementPort.class);
        LoanAdvancePort loanPort = mock(LoanAdvancePort.class);
        when(expensePort.outstandingReimbursement("tenant-1", "emp-1"))
                .thenReturn(new BigDecimal("1500"));
        when(loanPort.outstandingAdvances("tenant-1", "emp-1"))
                .thenReturn(new BigDecimal("500"));
        service.setExpenseSettlementPort(expensePort);
        service.setLoanAdvancePort(loanPort);
        record("INITIATED", "2026-07-15");
        when(payrollPort.salaryBase(anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(new BigDecimal("31000")));
        when(leavePort.encashableDays(anyString(), anyString(), anyString())).thenReturn(BigDecimal.ZERO);

        ExitResponseDto response = service.settleExit(CTX, "exit-1", new ExitSettleRequestDto(
                null, null, null, null, null, null, new BigDecimal("100"), null));

        ExitSettlementDto s = response.exit().settlement();
        // explicit HR reimbursement 100 wins over the port's 1500; advances 500 from port
        assertEquals(new BigDecimal("100"), s.reimbursementTotal());
        assertEquals(new BigDecimal("500"), s.advancesRecovered());
        assertEquals(new BigDecimal("14600"), s.netPayable());
        assertTrue(!s.unavailableReasons().contains("reimbursementTotal"));
        assertTrue(!s.unavailableReasons().contains("advancesRecovered"));
        assertTrue(s.unavailableReasons().contains("noticePayAmount"));
    }

    @Test
    void settlementJsonRoundTripsV14Fields() {
        ExitSettlementDto dto = new ExitSettlementDto(
                new BigDecimal("100"), new BigDecimal("50"), new BigDecimal("3"),
                new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("2"), new BigDecimal("153"),
                "INR", new BigDecimal("3000"), new BigDecimal("9000"), new BigDecimal("1.5"),
                new BigDecimal("1500"), new BigDecimal("500"),
                "lopDays: attendance LOP port not configured");
        ExitSettlementDto parsed = ExitServiceImpl.parseSettlement(ExitServiceImpl.toSettlementJson(dto));
        assertEquals(dto.noticePayAmount(), parsed.noticePayAmount());
        assertEquals(dto.gratuityAmount(), parsed.gratuityAmount());
        assertEquals(dto.lopDays(), parsed.lopDays());
        assertEquals(dto.reimbursementTotal(), parsed.reimbursementTotal());
        assertEquals(dto.advancesRecovered(), parsed.advancesRecovered());
        assertEquals(dto.unavailableReasons(), parsed.unavailableReasons());
        assertEquals(dto.netPayable(), parsed.netPayable());
    }

    @Test
    void creatingActiveFlowDeactivatesPreviouslyActiveFlowOfSameType() {
        ExitFlowConfigRepository flowRepo = mock(ExitFlowConfigRepository.class);
        ExitFlowConfig incumbent = flow("flow-old", "RESIGNATION", true, STEPS);
        when(flowRepo.save(any(ExitFlowConfig.class))).thenAnswer(inv -> {
            ExitFlowConfig f = inv.getArgument(0);
            if (f.getId() == null) {
                f.setId("flow-new");
            }
            return f;
        });
        when(flowRepo.findByTenantIdAndExitTypeAndIsActiveTrueAndDeletedAtIsNull(
                "tenant-1", "RESIGNATION")).thenReturn(List.of(incumbent));

        ExitFlowConfigServiceImpl flowService = new ExitFlowConfigServiceImpl(flowRepo);
        ExitFlowConfigResponseDto created = flowService.createFlow(CTX,
                new ExitFlowConfigCreateRequestDto("RESIGNATION", "Standard", STEPS, true));

        assertEquals(Boolean.TRUE, created.flow().isActive());
        assertEquals(Boolean.FALSE, incumbent.getIsActive());
        verify(flowRepo, times(2)).save(any(ExitFlowConfig.class));
    }
}
