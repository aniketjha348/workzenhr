package com.workzenhr.modules.payroll.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.ContractorTdsChallan;
import com.workzenhr.modules.payroll.domain.PayrollContractor;
import com.workzenhr.modules.payroll.domain.PayrollContractorPayslip;
import com.workzenhr.modules.payroll.infrastructure.ContractorTdsChallanRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorPayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Round-3/V3: the WorkZenHR-shaped 26Q text export
 * ({@code ContractorTdsService#build26qTextForActor}) — FY-quarter bucketing
 * reuses the T3 summary mapping (Q2 = Jul–Sep 2026, Q4 crosses into Jan–Mar
 * 2027), contractor identity is joined from the master, invalid FY/quarter
 * answers 400 before any repository read, and the summary polish
 * ({@code unmatchedChallanAmount}) counts principal deposited above the
 * quarter's deductions. Builder goldens live in
 * {@code Contractor26qExportTest}; the expected strings here are the same
 * documented WorkZenHR shape (NOT a verified FVU file).
 */
class ContractorTds26qExportTest {

    private static final String TENANT = "tenant-1";
    private static final String NOTICE =
            "# WorkZenHR 26Q-shaped export - NOT a verified FVU/NSDL 26Q file; transform and validate before filing\r\n";

    private final ContractorTdsChallanRepository challanRepository =
            mock(ContractorTdsChallanRepository.class);
    private final PayrollContractorPayslipRepository payslipRepository =
            mock(PayrollContractorPayslipRepository.class);
    private final PayrollContractorRepository contractorRepository =
            mock(PayrollContractorRepository.class);

    private ContractorTdsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ContractorTdsServiceImpl(challanRepository, payslipRepository, contractorRepository);
    }

    private static PayrollContractor contractor(String id, String name, String pan, String section) {
        PayrollContractor c = new PayrollContractor(id);
        c.setTenantId(TENANT);
        c.setName(name);
        c.setPan(pan);
        c.setTdsSection(section);
        return c;
    }

    private static PayrollContractorPayslip payslip(
            String id, String contractorId, int year, int month, String gross, String tds, String rate) {
        PayrollContractorPayslip p = new PayrollContractorPayslip();
        p.setId(id);
        p.setTenantId(TENANT);
        p.setContractorId(contractorId);
        p.setPeriodYear(year);
        p.setPeriodMonth(month);
        p.setGross(new BigDecimal(gross));
        p.setTds(new BigDecimal(tds));
        p.setTdsRateApplied(new BigDecimal(rate));
        return p;
    }

    private static ContractorTdsChallan challan(
            String id, String bsr, String serial, LocalDate date, String amount, String interest) {
        ContractorTdsChallan c = new ContractorTdsChallan(id);
        c.setTenantId(TENANT);
        c.setFyLabel("2026-27");
        c.setQuarter(2);
        c.setBsrCode(bsr);
        c.setChallanSerial(serial);
        c.setChallanDate(date);
        c.setAmount(new BigDecimal(amount));
        c.setInterest(new BigDecimal(interest));
        return c;
    }

    @Test
    void exportJoinsContractorIdentityAndBucketsQ2JulToSep2026() {
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(
                TENANT, 2026, List.of(7, 8, 9)))
                .thenReturn(List.of(
                        payslip("p-sep", "c-vikram", 2026, 9, "40000", "4000.00", "0.10"),
                        payslip("p-jul", "c-asha", 2026, 7, "50000", "1000.00", "0.02")));
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-asha"))
                .thenReturn(Optional.of(contractor("c-asha", "Asha Rao", "ABCDE1234F", "TECHNICAL_194J")));
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-vikram"))
                .thenReturn(Optional.of(contractor("c-vikram", "Vikram Shah", "FGHIJ5678K", "PROFESSIONAL_194J")));
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(TENANT, "2026-27", 2))
                .thenReturn(List.of(
                        challan("ch-2", "SBIN0281234", "0001234", LocalDate.of(2026, 9, 28), "5000", "50"),
                        challan("ch-1", "HDFC0001234", "0009876", LocalDate.of(2026, 7, 7), "1000", "0")));

        String text = service.build26qTextForActor(TENANT, "2026-27", 2);

        assertEquals(NOTICE
                + "#META|2026-27|2|2|2|5000|6000|50\r\n"
                + "D|Asha Rao|ABCDE1234F|TECHNICAL_194J|2026-07|50000|1000|2\r\n"
                + "D|Vikram Shah|FGHIJ5678K|PROFESSIONAL_194J|2026-09|40000|4000|10\r\n"
                + "C|HDFC0001234|0009876|2026-07-07|1000|0\r\n"
                + "C|SBIN0281234|0001234|2026-09-28|5000|50\r\n", text);
        verify(payslipRepository).findByTenantIdAndPeriodYearAndPeriodMonthIn(TENANT, 2026, List.of(7, 8, 9));
    }

    @Test
    void exportKeepsMoneyWhenContractorRowDoesNotResolve() {
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(
                TENANT, 2026, List.of(7, 8, 9)))
                .thenReturn(List.of(payslip("p-jul", "c-gone", 2026, 7, "50000", "1000", "0.02")));
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-gone")).thenReturn(Optional.empty());
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(TENANT, "2026-27", 2))
                .thenReturn(List.of());

        String text = service.build26qTextForActor(TENANT, "2026-27", 2);

        assertEquals(NOTICE
                + "#META|2026-27|2|1|0|1000|0|0\r\n"
                + "D||||2026-07|50000|1000|2\r\n", text);
    }

    @Test
    void exportQ4CrossesCalendarYearAndEmptyQuarterIsHeaderOnly() {
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(
                TENANT, 2027, List.of(1, 2, 3)))
                .thenReturn(List.of());
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(TENANT, "2026-27", 4))
                .thenReturn(List.of());

        String text = service.build26qTextForActor(TENANT, "2026-27", 4);

        assertEquals(NOTICE + "#META|2026-27|4|0|0|0|0|0\r\n", text);
        verify(payslipRepository).findByTenantIdAndPeriodYearAndPeriodMonthIn(TENANT, 2027, List.of(1, 2, 3));
    }

    @Test
    void exportRejectsInvalidFyOrQuarterWith400BeforeAnyRead() {
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.build26qTextForActor(TENANT, null, 2)).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.build26qTextForActor(TENANT, "2026-28", 2)).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.build26qTextForActor(TENANT, "2026-27", null)).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.build26qTextForActor(TENANT, "2026-27", 0)).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.build26qTextForActor(TENANT, "2026-27", 5)).status());
        verify(payslipRepository, never())
                .findByTenantIdAndPeriodYearAndPeriodMonthIn(any(), any(), any());
        verify(challanRepository, never())
                .findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(any(), any(), any());
    }

    @Test
    void legacyTwoArgWiringRefusesExport501() {
        ContractorTdsServiceImpl legacy = new ContractorTdsServiceImpl(challanRepository, payslipRepository);
        assertTrue(assertThrows(BusinessException.class,
                () -> legacy.build26qTextForActor(TENANT, "2026-27", 2)).status() == 501);
    }

    @Test
    void summaryUnmatchedCountsDepositsAboveDeductionsPerQuarter() {
        // Q1 over-deposited (150 deposited vs 100 deducted -> unmatched 50,
        // difference -50); Q2 under-deposited (0 vs 200 -> unmatched 0).
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(TENANT, 2026, List.of(4, 5, 6)))
                .thenReturn(List.of(payslip("p-apr", "c-1", 2026, 4, "5000", "100", "0.02")));
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(TENANT, 2026, List.of(7, 8, 9)))
                .thenReturn(List.of(payslip("p-jul", "c-1", 2026, 7, "10000", "200", "0.02")));
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(TENANT, 2026, List.of(10, 11, 12)))
                .thenReturn(List.of());
        when(payslipRepository.findByTenantIdAndPeriodYearAndPeriodMonthIn(TENANT, 2027, List.of(1, 2, 3)))
                .thenReturn(List.of());

        ContractorTdsChallan over = challan("ch-q1", "SBIN0281234", "S1", LocalDate.of(2026, 6, 20), "150", "5");
        over.setQuarter(1);
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(TENANT, "2026-27", 1))
                .thenReturn(List.of(over));
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(TENANT, "2026-27", 2))
                .thenReturn(List.of());
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(TENANT, "2026-27", 3))
                .thenReturn(List.of());
        when(challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(TENANT, "2026-27", 4))
                .thenReturn(List.of());

        ContractorTdsSummaryResponse summary = service.getSummaryForActor(TENANT, "2026-27");

        var q1 = summary.quarters().get(0);
        assertEquals(0, new BigDecimal("-50").compareTo(q1.difference()));
        assertEquals(0, new BigDecimal("50").compareTo(q1.unmatchedChallanAmount()));
        assertEquals(1, q1.challanCount());

        var q2 = summary.quarters().get(1);
        assertEquals(0, new BigDecimal("200").compareTo(q2.difference()));
        assertEquals(0, BigDecimal.ZERO.compareTo(q2.unmatchedChallanAmount()));

        assertEquals(0, new BigDecimal("50").compareTo(summary.totalUnmatchedChallanAmount()));
        // FY totals net the quarters (300 deducted - 150 deposited) even
        // though the unmatched total does not net across quarters.
        assertEquals(0, new BigDecimal("150").compareTo(summary.totalDifference()));
    }
}
