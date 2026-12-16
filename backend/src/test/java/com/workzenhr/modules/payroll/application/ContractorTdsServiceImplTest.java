package com.workzenhr.modules.payroll.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.calculators.FinancialYear;
import com.workzenhr.modules.payroll.domain.ContractorTdsChallan;
import com.workzenhr.modules.payroll.domain.PayrollContractorPayslip;
import com.workzenhr.modules.payroll.infrastructure.ContractorTdsChallanRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorPayslipRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Contractor 26Q challan register + quarterly summary (V30): register
 * CRUD with the (tenant, FY, quarter, serial) 409 guard, soft delete,
 * FY-label/quarter validation, and the deducted-vs-deposited summary
 * oracle over payslips seeded across FY quarters (calendar → FY mapping
 * Apr–Mar: Apr2026 → 2026-27 Q1, Jan2027 → 2026-27 Q4).
 */
class ContractorTdsServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String ACTOR = "payroll-admin@example.com";

    private final ContractorTdsChallanRepository challanRepository =
            mock(ContractorTdsChallanRepository.class);
    private final PayrollContractorPayslipRepository payslipRepository =
            mock(PayrollContractorPayslipRepository.class);

    private ContractorTdsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ContractorTdsServiceImpl(challanRepository, payslipRepository);
        when(challanRepository.save(any(ContractorTdsChallan.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private static ContractorTdsChallanCreateRequest createRequest(
            String fy, Integer quarter, String serial, String amount, String interest) {
        return new ContractorTdsChallanCreateRequest(
                fy, quarter, serial, "SBIN0281234", LocalDate.of(2026, 7, 10),
                amount == null ? null : new BigDecimal(amount),
                interest == null ? null : new BigDecimal(interest),
                "EPAY");
    }

    private static ContractorTdsChallan challan(
            String id, String fy, int quarter, String serial, String amount, String interest) {
        ContractorTdsChallan c = new ContractorTdsChallan(id);
        c.setTenantId(TENANT);
        c.setFyLabel(fy);
        c.setQuarter(quarter);
        c.setChallanSerial(serial);
        c.setAmount(new BigDecimal(amount));
        c.setInterest(new BigDecimal(interest));
        return c;
    }

    private static PayrollContractorPayslip payslip(String id, int year, int month, String tds) {
        PayrollContractorPayslip p = new PayrollContractorPayslip();
        p.setId(id);
        p.setTenantId(TENANT);
        p.setContractorId("c-1");
        p.setPeriodYear(year);
        p.setPeriodMonth(month);
        p.setTds(new BigDecimal(tds));
        return p;
    }

    // --- create ---

    @Test
    void createRecordsChallanWithActorAndDefaultsInterestToZero() {
        when(challanRepository
                .findByTenantIdAndFyLabelAndQuarterAndChallanSerialAndDeletedAtIsNull(
                        TENANT, "2026-27", 1, "0001234"))
                .thenReturn(Optional.empty());

        ContractorTdsChallanResponse response = service.createChallanForActor(
                TENANT, ACTOR, createRequest("2026-27", 1, "0001234", "1500.00", null));

        assertEquals("2026-27", response.fyLabel());
        assertEquals(1, response.quarter());
        assertEquals("0001234", response.challanSerial());
        assertEquals(0, new BigDecimal("1500.00").compareTo(response.amount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(response.interest()));
        assertEquals(ACTOR, response.createdBy());
        assertEquals("SBIN0281234", response.bsrCode());
        assertNotNull(response.createdAt());

        ArgumentCaptor<ContractorTdsChallan> captor = ArgumentCaptor.forClass(ContractorTdsChallan.class);
        verify(challanRepository).save(captor.capture());
        assertEquals(TENANT, captor.getValue().getTenantId());
        assertNull(captor.getValue().getDeletedAt());
    }

    @Test
    void createDuplicateSerialInSameFyQuarterConflicts409() {
        when(challanRepository
                .findByTenantIdAndFyLabelAndQuarterAndChallanSerialAndDeletedAtIsNull(
                        TENANT, "2026-27", 1, "0001234"))
                .thenReturn(Optional.of(challan("ch-1", "2026-27", 1, "0001234", "1500", "0")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("2026-27", 1, "0001234", "1500", null)));
        assertEquals(409, ex.status());
        verify(challanRepository, never()).save(any(ContractorTdsChallan.class));
    }

    @Test
    void sameSerialInDifferentQuarterIsAllowed() {
        when(challanRepository
                .findByTenantIdAndFyLabelAndQuarterAndChallanSerialAndDeletedAtIsNull(
                        TENANT, "2026-27", 2, "0001234"))
                .thenReturn(Optional.empty());

        ContractorTdsChallanResponse response = service.createChallanForActor(
                TENANT, ACTOR, createRequest("2026-27", 2, "0001234", "1500", "10"));

        assertEquals(2, response.quarter());
        assertEquals(0, new BigDecimal("10").compareTo(response.interest()));
    }

    @Test
    void createRejectsBadFyQuarterAndNegativeAmounts() {
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("2026-28", 1, "S1", "100", null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("26-27", 1, "S1", "100", null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest(null, 1, "S1", "100", null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("2026-27", 5, "S1", "100", null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("2026-27", 0, "S1", "100", null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("2026-27", 1, "S1", "-1", null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("2026-27", 1, "S1", "100", "-5"))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("2026-27", 1, "S1", null, null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createChallanForActor(
                        TENANT, ACTOR, createRequest("2026-27", 1, "  ", "100", null))).status());
        verify(challanRepository, never()).save(any(ContractorTdsChallan.class));
    }

    // --- list / patch / delete ---

    @Test
    void listByFyAndQuarterIsTenantScoped() {
        when(challanRepository
                .findByTenantIdAndFyLabelAndDeletedAtIsNullOrderByQuarterAscChallanDateAsc(
                        TENANT, "2026-27"))
                .thenReturn(List.of(challan("ch-1", "2026-27", 1, "S1", "100", "0")));

        List<ContractorTdsChallanResponse> rows = service.listChallansForActor(TENANT, "2026-27", null);
        assertEquals(1, rows.size());
        assertEquals("ch-1", rows.get(0).id());

        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(
                TENANT, "2026-27", 4))
                .thenReturn(List.of(challan("ch-2", "2026-27", 4, "S2", "200", "0")));
        rows = service.listChallansForActor(TENANT, "2026-27", 4);
        assertEquals(1, rows.size());
        assertEquals(4, rows.get(0).quarter());

        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.listChallansForActor(TENANT, null, 2)).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.listChallansForActor(TENANT, "2026-28", null)).status());
    }

    @Test
    void patchUpdatesMutablesOnlyAndDeleteSoftDeletes() {
        ContractorTdsChallan existing = challan("ch-1", "2026-27", 1, "S1", "100", "0");
        when(challanRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "ch-1"))
                .thenReturn(Optional.of(existing));

        ContractorTdsChallanResponse patched = service.patchChallanForActor(
                TENANT, ACTOR, "ch-1", new ContractorTdsChallanPatchRequest(
                        "SBIN0999999", LocalDate.of(2026, 7, 15),
                        new BigDecimal("125"), new BigDecimal("5"), "CHEQUE"));
        assertEquals(0, new BigDecimal("125").compareTo(patched.amount()));
        assertEquals(0, new BigDecimal("5").compareTo(patched.interest()));
        assertEquals("SBIN0999999", patched.bsrCode());
        // Identity fields untouched by patch.
        assertEquals("2026-27", existing.getFyLabel());
        assertEquals(1, existing.getQuarter());
        assertEquals("S1", existing.getChallanSerial());

        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.patchChallanForActor(TENANT, ACTOR, "ch-1",
                        new ContractorTdsChallanPatchRequest(null, null, new BigDecimal("-1"), null, null)))
                .status());

        ContractorTdsChallanResponse deleted = service.deleteChallanForActor(TENANT, ACTOR, "ch-1");
        assertNotNull(existing.getDeletedAt());
        assertEquals("ch-1", deleted.id());

        // Foreign/unknown id → 404 (tenant-scoped lookup misses).
        when(challanRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "ch-x"))
                .thenReturn(Optional.empty());
        assertEquals(404, assertThrows(BusinessException.class,
                () -> service.deleteChallanForActor(TENANT, ACTOR, "ch-x")).status());
    }

    // --- FY mapping (reused FinancialYear calculator) ---

    @Test
    void financialYearMappingBoundaries() {
        // Apr 2026 opens FY2026-27 Q1; Jan/Mar 2027 close it at Q4.
        assertEquals("2026-27", FinancialYear.financialYearOf(2026, 4));
        assertEquals(1, FinancialYear.currentQuarter(LocalDate.of(2026, 4, 1)));
        assertEquals(1, FinancialYear.currentQuarter(LocalDate.of(2026, 6, 1)));
        assertEquals(2, FinancialYear.currentQuarter(LocalDate.of(2026, 7, 1)));
        assertEquals(3, FinancialYear.currentQuarter(LocalDate.of(2026, 12, 1)));
        assertEquals("2026-27", FinancialYear.financialYearOf(2027, 1));
        assertEquals(4, FinancialYear.currentQuarter(LocalDate.of(2027, 1, 1)));
        assertEquals("2026-27", FinancialYear.financialYearOf(2027, 3));
        assertEquals(4, FinancialYear.currentQuarter(LocalDate.of(2027, 3, 1)));
        // Apr 2027 starts the NEXT financial year.
        assertEquals("2027-28", FinancialYear.financialYearOf(2027, 4));
        assertEquals(1, FinancialYear.currentQuarter(LocalDate.of(2027, 4, 1)));

        assertEquals(2026, ContractorTdsServiceImpl.fyStartYear("2026-27"));
        assertEquals(List.of(4, 5, 6), ContractorTdsServiceImpl.monthsOfQuarter(1));
        assertEquals(List.of(1, 2, 3), ContractorTdsServiceImpl.monthsOfQuarter(4));
    }

    // --- summary oracle ---

    @Test
    void summaryReconcilesDeductedVsDepositedPerFyQuarter() {
        // FY2026-27 buckets: Q1 = Apr–Jun 2026, Q2 = Jul–Sep 2026,
        // Q3 = Oct–Dec 2026, Q4 = Jan–Mar 2027.
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(
                TENANT, 2026, List.of(4, 5, 6)))
                .thenReturn(List.of(
                        payslip("p-apr", 2026, 4, "100.00"),
                        payslip("p-jun", 2026, 6, "50.00")));
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(
                TENANT, 2026, List.of(7, 8, 9)))
                .thenReturn(List.of(payslip("p-jul", 2026, 7, "200.00")));
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(
                TENANT, 2026, List.of(10, 11, 12)))
                .thenReturn(List.of());
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(
                TENANT, 2027, List.of(1, 2, 3)))
                .thenReturn(List.of(
                        payslip("p-jan27", 2027, 1, "300.00"),
                        payslip("p-mar27", 2027, 3, "25.00")));

        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(
                TENANT, "2026-27", 1))
                .thenReturn(List.of(challan("ch-1", "2026-27", 1, "S1", "120.00", "5.00")));
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(
                TENANT, "2026-27", 2))
                .thenReturn(List.of());
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(
                TENANT, "2026-27", 3))
                .thenReturn(List.of());
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(
                TENANT, "2026-27", 4))
                .thenReturn(List.of(
                        challan("ch-2", "2026-27", 4, "S2", "300.00", "0"),
                        challan("ch-3", "2026-27", 4, "S3", "25.00", "2.50")));

        ContractorTdsSummaryResponse summary = service.getSummaryForActor(TENANT, "2026-27");

        assertEquals("2026-27", summary.fyLabel());
        assertEquals(4, summary.quarters().size());

        var q1 = summary.quarters().get(0);
        assertEquals(1, q1.quarter());
        assertEquals(0, new BigDecimal("150.00").compareTo(q1.totalTdsDeducted()));
        assertEquals(0, new BigDecimal("120.00").compareTo(q1.totalChallanAmount()));
        assertEquals(0, new BigDecimal("5.00").compareTo(q1.totalInterest()));
        assertEquals(0, new BigDecimal("30.00").compareTo(q1.difference()));
        assertEquals(1, q1.challanCount());

        var q2 = summary.quarters().get(1);
        assertEquals(0, new BigDecimal("200.00").compareTo(q2.totalTdsDeducted()));
        assertEquals(0, BigDecimal.ZERO.compareTo(q2.totalChallanAmount()));
        assertEquals(0, new BigDecimal("200.00").compareTo(q2.difference()));
        assertEquals(0, q2.challanCount());

        var q3 = summary.quarters().get(2);
        assertEquals(0, BigDecimal.ZERO.compareTo(q3.totalTdsDeducted()));
        assertEquals(0, BigDecimal.ZERO.compareTo(q3.difference()));

        // Q4 crosses the calendar-year boundary (Jan–Mar 2027).
        var q4 = summary.quarters().get(3);
        assertEquals(4, q4.quarter());
        assertEquals(0, new BigDecimal("325.00").compareTo(q4.totalTdsDeducted()));
        assertEquals(0, new BigDecimal("325.00").compareTo(q4.totalChallanAmount()));
        assertEquals(0, new BigDecimal("2.50").compareTo(q4.totalInterest()));
        assertEquals(0, BigDecimal.ZERO.compareTo(q4.difference()));
        assertEquals(2, q4.challanCount());

        // FY totals: deducted 675, deposited 445, interest 7.50, diff 230.
        assertEquals(0, new BigDecimal("675.00").compareTo(summary.totalTdsDeducted()));
        assertEquals(0, new BigDecimal("445.00").compareTo(summary.totalChallanAmount()));
        assertEquals(0, new BigDecimal("7.50").compareTo(summary.totalInterest()));
        assertEquals(0, new BigDecimal("230.00").compareTo(summary.totalDifference()));
        assertTrue(summary.quarters().stream().allMatch(q -> q.totalInterest() != null));
    }

    @Test
    void summaryRejectsMalformedFinancialYear() {
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.getSummaryForActor(TENANT, null)).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.getSummaryForActor(TENANT, "2026")).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.getSummaryForActor(TENANT, "2026-28")).status());
        verify(payslipRepository, never())
                .findByTenantIdAndPeriodYearAndPeriodMonthIn(any(), any(), any());
    }
}
