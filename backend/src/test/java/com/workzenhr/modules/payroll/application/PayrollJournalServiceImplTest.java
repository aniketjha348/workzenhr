package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollGlConfig;
import com.workzenhr.modules.payroll.domain.PayrollJournal;
import com.workzenhr.modules.payroll.domain.PayrollJournalLine;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.PayrollGlConfigRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollJournalLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollJournalRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Service tests for {@link PayrollJournalServiceImpl}: PAID/LOCKED gate
 * (409), idempotent regeneration (delete-then-rewrite), tenant scoping
 * (404 across tenants), balanced posting from the hand-oracle payslip
 * (totals ₹76,075 = the builder test's anchor case), and slice-T10
 * timing/clearing oracles (period 10/2026 paid 2026-11-05: CASH dates
 * 2026-11-05, ACCRUAL dates 2026-10-31). Slice U2 adds provision-through-
 * service totals (₹79,063) and accrual-reversal oracles (accrual dated
 * 2026-10-31 reverses dated 2026-11-01; CASH and double reversals 409;
 * regeneration deletes the reversal before the original).
 */
class PayrollJournalServiceImplTest {

    private static final String TENANT = "tenant-a";
    private static final String RUN_ID = "run-1";
    private static final String ACTOR = "finance@acme.test";

    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    private final SalaryComponentRepository componentRepository = mock(SalaryComponentRepository.class);
    private final PayrollJournalRepository journalRepository = mock(PayrollJournalRepository.class);
    private final PayrollJournalLineRepository journalLineRepository = mock(PayrollJournalLineRepository.class);
    private final PayrollGlConfigRepository glConfigRepository = mock(PayrollGlConfigRepository.class);
    private final PayrollJournalServiceImpl service = new PayrollJournalServiceImpl(
            runRepository, payslipRepository, componentRepository, journalRepository, journalLineRepository,
            glConfigRepository);

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private PayrollRun run(String status) {
        return run(status, 12, 2026, "2026-12-31T10:00:00");
    }

    private PayrollRun run(String status, Integer month, Integer year, String paidAt) {
        PayrollRun run = new PayrollRun();
        run.setId(RUN_ID);
        run.setTenantId(TENANT);
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        run.setStatus(status);
        run.setPaidAt(paidAt == null ? null : LocalDateTime.parse(paidAt));
        return run;
    }

    /** T10 timing-oracle run: period 10/2026 paid 2026-11-05. */
    private PayrollRun octoberRun(String status) {
        return run(status, 10, 2026, "2026-11-05T09:30:00");
    }

    private PayrollGlConfig glConfig(String clearingCode, String clearingName, boolean accrualDefault) {
        PayrollGlConfig config = new PayrollGlConfig(TENANT);
        config.setClearingAccountCode(clearingCode);
        config.setClearingAccountName(clearingName);
        config.setAccrualDefault(accrualDefault);
        return config;
    }

    private void stubGlConfig(PayrollGlConfig config) {
        when(glConfigRepository.findByTenantId(TENANT)).thenReturn(Optional.ofNullable(config));
    }

    /** Oct-2026 paid run + hand payslips + no prior journal, ready to generate. */
    private void stubOctoberRun() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(octoberRun("PAID")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(handPayslip()));
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of());
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.empty());
        stubSaves();
    }

    /** Same hand-oracle buckets as PayrollJournalBuilderTest (net 57,800). */
    private Payslip handPayslip() {
        Payslip payslip = new Payslip();
        payslip.setId("ps-1");
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(RUN_ID);
        payslip.setEmployeeId("emp-1");
        payslip.setWorkingDays(30);
        payslip.setPaidDays(bd("30"));
        payslip.setBasic(bd("50000"));
        payslip.setHra(bd("20000"));
        payslip.setAllowances(bd("0"));
        payslip.setVariablePay(bd("0"));
        payslip.setGross(bd("70000"));
        payslip.setPfEmployee(bd("6000"));
        payslip.setEsiEmployee(bd("0"));
        payslip.setTds(bd("5000"));
        payslip.setProfessionalTax(bd("200"));
        payslip.setLwf(bd("0"));
        payslip.setLwfEmployer(bd("0"));
        payslip.setOtherDeductions(bd("1000"));
        payslip.setTotalDeductions(bd("12200"));
        payslip.setNet(bd("57800"));
        payslip.setEmployerPf(bd("6000"));
        payslip.setEmployerEsi(bd("0"));
        payslip.setEdli(bd("75"));
        payslip.setEpsWages(bd("15000"));
        payslip.setPfWages(bd("50000"));
        // U2 zero provisions: the ₹76,075 anchor journals exactly as pre-U2.
        payslip.setGratuityProvision(bd("0"));
        payslip.setStatutoryBonus(bd("0"));
        payslip.setCalculationSnapshot(null);
        return payslip;
    }

    private void stubRunAndPayslips(String status) {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run(status)));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(handPayslip()));
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of());
        stubGlConfig(null);
    }

    private void stubSaves() {
        when(journalRepository.save(any(PayrollJournal.class))).thenAnswer(inv -> {
            PayrollJournal journal = inv.getArgument(0);
            journal.setId("journal-new");
            return journal;
        });
        when(journalLineRepository.save(any(PayrollJournalLine.class))).thenAnswer(inv -> {
            PayrollJournalLine line = inv.getArgument(0);
            line.setId("line-" + line.getSortOrder());
            return line;
        });
    }

    /** U2 accrual original dated period-end 2026-10-31 (totals = anchor 76,075). */
    private PayrollJournal accrualJournal(String timing) {
        PayrollJournal journal = new PayrollJournal();
        journal.setId("journal-accrual");
        journal.setTenantId(TENANT);
        journal.setPayrollRunId(RUN_ID);
        journal.setJournalDate(java.time.LocalDate.parse("2026-10-31"));
        journal.setNarration("Payroll journal period 2026-10 run run-1 — Accrual basis");
        journal.setTotalDebit(bd("76075"));
        journal.setTotalCredit(bd("76075"));
        journal.setCreatedBy(ACTOR);
        journal.setStatus("POSTED");
        journal.setTiming(timing);
        journal.setReversesJournalId(null);
        return journal;
    }

    private PayrollJournalLine journalLine(String id, String journalId, String accountCode,
                                           String debit, String credit, String componentKey,
                                           String employeeId, int sortOrder) {
        PayrollJournalLine line = new PayrollJournalLine();
        line.setId(id);
        line.setTenantId(TENANT);
        line.setJournalId(journalId);
        line.setAccountCode(accountCode);
        line.setAccountName(accountCode);
        line.setDebit(bd(debit));
        line.setCredit(bd(credit));
        line.setComponentKey(componentKey);
        line.setEmployeeId(employeeId);
        line.setSortOrder(sortOrder);
        return line;
    }

    /** Lines of {@link #accrualJournal}: run-level Dr/Cr plus one employee-level line. */
    private List<PayrollJournalLine> accrualLines() {
        return List.of(
                journalLine("line-a1", "journal-accrual", "SALARY_EXPENSE", "50000", "0", "BASIC", null, 1),
                journalLine("line-a2", "journal-accrual", "SALARY_PAYABLE_NET", "0", "57800", null, null, 2),
                journalLine("line-a3", "journal-accrual", "PF_EMPLOYEE_PAYABLE", "0", "6000",
                        "PF_EMPLOYEE", "emp-1", 3));
    }

    /** Stubs a reversible ACCRUAL original (no reversal yet) against the mocks. */
    private void stubAccrualOriginal(PayrollJournal original) {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(octoberRun("PAID")));
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(original));
        when(journalRepository.findByTenantIdAndReversesJournalId(TENANT, original.getId()))
                .thenReturn(Optional.empty());
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, original.getId())).thenReturn(accrualLines());
        stubSaves();
    }

    @Test
    void generationRefusesUnpaidRunWith409() {
        stubRunAndPayslips("APPROVED");

        assertThatThrownBy(() -> service.generateJournalForRun(TENANT, ACTOR, RUN_ID, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
        verify(journalRepository, never()).save(any());
    }

    @Test
    void generationPostsBalancedJournalDatedAtPayment() {
        stubRunAndPayslips("PAID");
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.empty());
        stubSaves();

        PayrollJournalResponse response = service.generateJournalForRun(TENANT, ACTOR, RUN_ID, false);

        assertThat(response.totalDebit()).isEqualByComparingTo("76075");
        assertThat(response.totalCredit()).isEqualByComparingTo("76075");
        assertThat(response.status()).isEqualTo("POSTED");
        assertThat(response.createdBy()).isEqualTo(ACTOR);
        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-12-31"));
        assertThat(response.timing()).isEqualTo("CASH");
        assertThat(response.narration()).endsWith("— Cash basis");
        assertThat(response.lines()).isNotEmpty();
        assertThat(response.lines()).allSatisfy(line ->
                assertThat(line.journalId()).isEqualTo("journal-new"));
    }

    @Test
    void regenerationDeletesPreviousJournalThenReposts() {
        stubRunAndPayslips("LOCKED");
        PayrollJournal existing = new PayrollJournal();
        existing.setId("journal-old");
        existing.setTenantId(TENANT);
        existing.setPayrollRunId(RUN_ID);
        PayrollJournalLine oldLine = new PayrollJournalLine();
        oldLine.setId("line-old");
        oldLine.setTenantId(TENANT);
        oldLine.setJournalId("journal-old");
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(existing));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(TENANT, "journal-old"))
                .thenReturn(List.of(oldLine));
        stubSaves();

        PayrollJournalResponse response = service.generateJournalForRun(TENANT, ACTOR, RUN_ID, false);

        verify(journalLineRepository).deleteAllInBatch(List.of(oldLine));
        verify(journalRepository).deleteAllInBatch(List.of(existing));
        ArgumentCaptor<PayrollJournal> captor = ArgumentCaptor.forClass(PayrollJournal.class);
        verify(journalRepository).save(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo("journal-new");
        assertThat(response.totalDebit()).isEqualByComparingTo("76075");
    }

    @Test
    void foreignTenantRunIs404() {
        when(runRepository.findByTenantIdAndId("tenant-b", RUN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.generateJournalForRun("tenant-b", ACTOR, RUN_ID, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(404));
        verify(journalRepository, never()).save(any());
    }

    @Test
    void getWithoutJournalIs404() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run("PAID")));
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getJournalForRun(TENANT, RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(404));
    }

    @Test
    void malformedSnapshotFails400AndPostsNothing() {
        stubRunAndPayslips("PAID");
        Payslip broken = handPayslip();
        broken.setCalculationSnapshot("{not-json");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(broken));

        assertThatThrownBy(() -> service.generateJournalForRun(TENANT, ACTOR, RUN_ID, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        verify(journalRepository, never()).save(any());
    }

    // ------------------------------------------------------------------
    // Slice T10: timing oracles (period 10/2026, paid 2026-11-05)
    // ------------------------------------------------------------------

    @Test
    void cashTimingDatesAtPaidAtWithCashSuffix() {
        stubOctoberRun();
        stubGlConfig(null);

        PayrollJournalResponse response = service.generateJournalForRun(
                TENANT, ACTOR, RUN_ID, false, JournalTiming.CASH);

        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-11-05"));
        assertThat(response.timing()).isEqualTo("CASH");
        assertThat(response.narration()).isEqualTo(
                "Payroll journal period 2026-10 run run-1 — Cash basis");
    }

    @Test
    void accrualTimingDatesAtPeriodMonthEndWithAccrualSuffix() {
        stubOctoberRun();
        stubGlConfig(null);

        PayrollJournalResponse response = service.generateJournalForRun(
                TENANT, ACTOR, RUN_ID, false, JournalTiming.ACCRUAL);

        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-10-31"));
        assertThat(response.timing()).isEqualTo("ACCRUAL");
        assertThat(response.narration()).isEqualTo(
                "Payroll journal period 2026-10 run run-1 — Accrual basis");
        assertThat(response.totalDebit()).isEqualByComparingTo("76075");
    }

    @Test
    void nullTimingUsesConfigAccrualDefault() {
        stubOctoberRun();
        stubGlConfig(glConfig("SALARY_PAYABLE_NET", null, true));

        PayrollJournalResponse response = service.generateJournalForRun(
                TENANT, ACTOR, RUN_ID, false, null);

        assertThat(response.timing()).isEqualTo("ACCRUAL");
        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-10-31"));
    }

    @Test
    void nullTimingWithoutConfigRowDefaultsToCash() {
        stubOctoberRun();
        stubGlConfig(null);

        PayrollJournalResponse response = service.generateJournalForRun(
                TENANT, ACTOR, RUN_ID, false, null);

        assertThat(response.timing()).isEqualTo("CASH");
        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-11-05"));
    }

    @Test
    void explicitCashOverridesConfigAccrualDefault() {
        stubOctoberRun();
        stubGlConfig(glConfig("SALARY_PAYABLE_NET", null, true));

        PayrollJournalResponse response = service.generateJournalForRun(
                TENANT, ACTOR, RUN_ID, false, JournalTiming.CASH);

        assertThat(response.timing()).isEqualTo("CASH");
        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-11-05"));
    }

    @Test
    void legacyFourArgAlwaysPostsCashEvenWithAccrualDefault() {
        // Mark-paid hook semantics: the 4-arg overload never consults the default.
        stubOctoberRun();
        stubGlConfig(glConfig("SALARY_PAYABLE_NET", null, true));

        PayrollJournalResponse response = service.generateJournalForRun(TENANT, ACTOR, RUN_ID, false);

        assertThat(response.timing()).isEqualTo("CASH");
        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-11-05"));
    }

    @Test
    void accrualWithMissingPeriodFails400AndPostsNothing() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("PAID", null, 2026, "2026-11-05T09:30:00")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(handPayslip()));
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of());
        stubGlConfig(null);

        assertThatThrownBy(() -> service.generateJournalForRun(
                TENANT, ACTOR, RUN_ID, false, JournalTiming.ACCRUAL))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        verify(journalRepository, never()).save(any());
    }

    @Test
    void configClearingOverrideChangesNetLineTotalsUnchanged() {
        stubOctoberRun();
        stubGlConfig(glConfig("2100-NET-PAY-CLEARING", "Net pay clearing (bank)", false));

        PayrollJournalResponse response = service.generateJournalForRun(
                TENANT, ACTOR, RUN_ID, false, JournalTiming.CASH);

        assertThat(response.totalDebit()).isEqualByComparingTo("76075");
        assertThat(response.totalCredit()).isEqualByComparingTo("76075");
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("2100-NET-PAY-CLEARING");
            assertThat(line.accountName()).isEqualTo("Net pay clearing (bank)");
            assertThat(line.credit()).isEqualByComparingTo("57800");
            assertThat(line.componentKey()).isNull();
        });
        assertThat(response.lines()).noneMatch(line -> "SALARY_PAYABLE_NET".equals(line.accountCode()));
    }

    @Test
    void regenerateAcrossTimingSwitchReplacesJournalAndTiming() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(octoberRun("LOCKED")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(handPayslip()));
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of());
        stubGlConfig(null);
        PayrollJournal existing = new PayrollJournal();
        existing.setId("journal-old");
        existing.setTenantId(TENANT);
        existing.setPayrollRunId(RUN_ID);
        existing.setTiming("CASH");
        PayrollJournalLine oldLine = new PayrollJournalLine();
        oldLine.setId("line-old");
        oldLine.setTenantId(TENANT);
        oldLine.setJournalId("journal-old");
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(existing));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(TENANT, "journal-old"))
                .thenReturn(List.of(oldLine));
        stubSaves();

        PayrollJournalResponse response = service.generateJournalForRun(
                TENANT, ACTOR, RUN_ID, false, JournalTiming.ACCRUAL);

        verify(journalLineRepository).deleteAllInBatch(List.of(oldLine));
        verify(journalRepository).deleteAllInBatch(List.of(existing));
        ArgumentCaptor<PayrollJournal> captor = ArgumentCaptor.forClass(PayrollJournal.class);
        verify(journalRepository).save(captor.capture());
        assertThat(captor.getValue().getTiming()).isEqualTo("ACCRUAL");
        assertThat(response.timing()).isEqualTo("ACCRUAL");
        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-10-31"));
    }

    @Test
    void legacyJournalWithoutTimingReadsCash() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run("PAID")));
        PayrollJournal journal = new PayrollJournal();
        journal.setId("journal-legacy");
        journal.setTenantId(TENANT);
        journal.setPayrollRunId(RUN_ID);
        journal.setTiming(null);
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(journal));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(TENANT, "journal-legacy"))
                .thenReturn(List.of());

        PayrollJournalResponse response = service.getJournalForRun(TENANT, RUN_ID);

        assertThat(response.timing()).isEqualTo("CASH");
    }

    // ------------------------------------------------------------------
    // Slice T10: GL config get/upsert
    // ------------------------------------------------------------------

    @Test
    void getGlConfigWithoutRowReturnsBuilderDefaults() {
        stubGlConfig(null);

        PayrollGlConfigResponse response = service.getGlConfig(TENANT);

        assertThat(response.clearingAccountCode()).isEqualTo("SALARY_PAYABLE_NET");
        assertThat(response.clearingAccountName()).isEqualTo("Salary payable (net)");
        assertThat(response.accrualDefault()).isFalse();
    }

    @Test
    void getGlConfigReturnsStoredRow() {
        stubGlConfig(glConfig("2100-NET-PAY-CLEARING", "Net pay clearing (bank)", true));

        PayrollGlConfigResponse response = service.getGlConfig(TENANT);

        assertThat(response.clearingAccountCode()).isEqualTo("2100-NET-PAY-CLEARING");
        assertThat(response.clearingAccountName()).isEqualTo("Net pay clearing (bank)");
        assertThat(response.accrualDefault()).isTrue();
    }

    @Test
    void upsertGlConfigInsertsRowWhenAbsent() {
        stubGlConfig(null);
        when(glConfigRepository.save(any(PayrollGlConfig.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        PayrollGlConfigResponse response = service.upsertGlConfig(
                TENANT, " 2100-NET-PAY-CLEARING ", "Net pay clearing (bank)", true);

        assertThat(response.clearingAccountCode()).isEqualTo("2100-NET-PAY-CLEARING");
        assertThat(response.clearingAccountName()).isEqualTo("Net pay clearing (bank)");
        assertThat(response.accrualDefault()).isTrue();
        ArgumentCaptor<PayrollGlConfig> captor = ArgumentCaptor.forClass(PayrollGlConfig.class);
        verify(glConfigRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
    }

    @Test
    void upsertGlConfigUpdatesExistingRowInPlace() {
        PayrollGlConfig existing = glConfig("OLD-CODE", "Old name", false);
        stubGlConfig(existing);
        when(glConfigRepository.save(any(PayrollGlConfig.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        PayrollGlConfigResponse response = service.upsertGlConfig(
                TENANT, "NEW-CODE", null, null);

        assertThat(response.clearingAccountCode()).isEqualTo("NEW-CODE");
        assertThat(response.clearingAccountName()).isNull();
        assertThat(response.accrualDefault()).isFalse();
        assertThat(existing.getClearingAccountCode()).isEqualTo("NEW-CODE");
        verify(glConfigRepository).save(existing);
    }

    @Test
    void upsertGlConfigWithBlankCodeFails400AndSavesNothing() {
        stubGlConfig(null);

        assertThatThrownBy(() -> service.upsertGlConfig(TENANT, "  ", "Name", true))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        verify(glConfigRepository, never()).save(any());
    }

    // ------------------------------------------------------------------
    // Slice U2: provision postings through the service
    // ------------------------------------------------------------------

    @Test
    void generationPostsProvisionPairsThroughServiceWithoutTouchingNet() {
        Payslip withProvisions = handPayslip();
        withProvisions.setGratuityProvision(bd("2405")); // engine value on basic 50000
        withProvisions.setStatutoryBonus(bd("583"));
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run("PAID")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(withProvisions));
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of());
        stubGlConfig(null);
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.empty());
        stubSaves();

        PayrollJournalResponse response = service.generateJournalForRun(TENANT, ACTOR, RUN_ID, false);

        // 76,075 anchor + 2,405 + 583 = 79,063; net clearing still 57,800.
        assertThat(response.totalDebit()).isEqualByComparingTo("79063");
        assertThat(response.totalCredit()).isEqualByComparingTo("79063");
        assertThat(response.isReversal()).isFalse();
        assertThat(response.reversesJournalId()).isNull();
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("GRATUITY_PROVISION_EXPENSE");
            assertThat(line.componentKey()).isEqualTo("GRATUITY_PROVISION");
            assertThat(line.debit()).isEqualByComparingTo("2405");
        });
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("GRATUITY_PROVISION_PAYABLE");
            assertThat(line.credit()).isEqualByComparingTo("2405");
        });
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("STATUTORY_BONUS_EXPENSE");
            assertThat(line.debit()).isEqualByComparingTo("583");
        });
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("STATUTORY_BONUS_PAYABLE");
            assertThat(line.credit()).isEqualByComparingTo("583");
        });
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("SALARY_PAYABLE_NET");
            assertThat(line.credit()).isEqualByComparingTo("57800");
        });
    }

    // ------------------------------------------------------------------
    // Slice U2: accrual reversal
    // ------------------------------------------------------------------

    @Test
    void reverseAccrualMirrorsLinesDatesNextMonthAndTotalsEqualOriginal() {
        stubAccrualOriginal(accrualJournal("ACCRUAL"));

        PayrollJournalResponse response =
                service.reverseAccrualJournalForRun(TENANT, ACTOR, RUN_ID);

        assertThat(response.reversesJournalId()).isEqualTo("journal-accrual");
        assertThat(response.isReversal()).isTrue();
        assertThat(response.payrollRunId()).isEqualTo(RUN_ID);
        assertThat(response.timing()).isEqualTo("ACCRUAL");
        assertThat(response.status()).isEqualTo("POSTED");
        // Accrual dated 2026-10-31 (period-end) + 1 day = 2026-11-01.
        assertThat(response.journalDate()).isEqualTo(java.time.LocalDate.parse("2026-11-01"));
        assertThat(response.narration()).endsWith("Reversal of journal-accrual");
        assertThat(response.totalDebit()).isEqualByComparingTo("76075");
        assertThat(response.totalCredit()).isEqualByComparingTo("76075");
        assertThat(response.lines()).hasSize(3);
        // Exact mirror: Dr SALARY_EXPENSE 50000 becomes Cr 50000, same component.
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("SALARY_EXPENSE");
            assertThat(line.componentKey()).isEqualTo("BASIC");
            assertThat(line.debit()).isEqualByComparingTo("0");
            assertThat(line.credit()).isEqualByComparingTo("50000");
            assertThat(line.sortOrder()).isEqualTo(1);
        });
        // Cr net clearing 57800 becomes Dr 57800.
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("SALARY_PAYABLE_NET");
            assertThat(line.debit()).isEqualByComparingTo("57800");
            assertThat(line.credit()).isEqualByComparingTo("0");
        });
        // Employee-level granularity preserved on the mirrored line.
        assertThat(response.lines()).anySatisfy(line -> {
            assertThat(line.accountCode()).isEqualTo("PF_EMPLOYEE_PAYABLE");
            assertThat(line.componentKey()).isEqualTo("PF_EMPLOYEE");
            assertThat(line.employeeId()).isEqualTo("emp-1");
            assertThat(line.debit()).isEqualByComparingTo("6000");
            assertThat(line.credit()).isEqualByComparingTo("0");
        });
        ArgumentCaptor<PayrollJournal> captor = ArgumentCaptor.forClass(PayrollJournal.class);
        verify(journalRepository).save(captor.capture());
        assertThat(captor.getValue().getReversesJournalId()).isEqualTo("journal-accrual");
        assertThat(captor.getValue().isReversal()).isTrue();
    }

    @Test
    void reverseAccrualTwiceIs409AndPostsNothingSecondTime() {
        PayrollJournal original = accrualJournal("ACCRUAL");
        stubAccrualOriginal(original);
        PayrollJournal existingReversal = accrualJournal("ACCRUAL");
        existingReversal.setId("journal-reversal");
        existingReversal.setReversesJournalId("journal-accrual");
        when(journalRepository.findByTenantIdAndReversesJournalId(TENANT, "journal-accrual"))
                .thenReturn(Optional.of(existingReversal));

        assertThatThrownBy(() -> service.reverseAccrualJournalForRun(TENANT, ACTOR, RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
        verify(journalRepository, never()).save(any());
    }

    @Test
    void reverseCashJournalIs409Timing() {
        stubAccrualOriginal(accrualJournal("CASH"));

        assertThatThrownBy(() -> service.reverseAccrualJournalForRun(TENANT, ACTOR, RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
        verify(journalRepository, never()).save(any());
    }

    @Test
    void reverseWithoutJournalIs404() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(octoberRun("PAID")));
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reverseAccrualJournalForRun(TENANT, ACTOR, RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(404));
        verify(journalRepository, never()).save(any());
    }

    @Test
    void regenerateDeletesReversalAndOriginalThenRepostsOriginal() {
        stubRunAndPayslips("LOCKED");
        PayrollJournal original = new PayrollJournal();
        original.setId("journal-old");
        original.setTenantId(TENANT);
        original.setPayrollRunId(RUN_ID);
        PayrollJournal reversal = new PayrollJournal();
        reversal.setId("journal-reversal");
        reversal.setTenantId(TENANT);
        reversal.setPayrollRunId(RUN_ID);
        reversal.setReversesJournalId("journal-old");
        PayrollJournalLine oldLine = journalLine("line-old", "journal-old", "SALARY_EXPENSE",
                "50000", "0", "BASIC", null, 1);
        PayrollJournalLine reversalLine = journalLine("line-rev", "journal-reversal",
                "SALARY_EXPENSE", "0", "50000", "BASIC", null, 1);
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(original));
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNotNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(reversal));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(TENANT, "journal-old"))
                .thenReturn(List.of(oldLine));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(TENANT, "journal-reversal"))
                .thenReturn(List.of(reversalLine));
        stubSaves();

        PayrollJournalResponse response = service.generateJournalForRun(TENANT, ACTOR, RUN_ID, false);

        // Both headers (and their lines) deleted in the generating tx.
        verify(journalLineRepository).deleteAllInBatch(List.of(reversalLine));
        verify(journalLineRepository).deleteAllInBatch(List.of(oldLine));
        verify(journalRepository).deleteAllInBatch(List.of(reversal));
        verify(journalRepository).deleteAllInBatch(List.of(original));
        ArgumentCaptor<PayrollJournal> captor = ArgumentCaptor.forClass(PayrollJournal.class);
        verify(journalRepository).save(captor.capture());
        assertThat(captor.getValue().getReversesJournalId()).isNull();
        assertThat(response.isReversal()).isFalse();
        assertThat(response.totalDebit()).isEqualByComparingTo("76075");
    }

    @Test
    void getReturnsOriginalEvenWhenReversalExists() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(octoberRun("PAID")));
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(accrualJournal("ACCRUAL")));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, "journal-accrual")).thenReturn(accrualLines());

        PayrollJournalResponse response = service.getJournalForRun(TENANT, RUN_ID);

        assertThat(response.id()).isEqualTo("journal-accrual");
        assertThat(response.reversesJournalId()).isNull();
        assertThat(response.isReversal()).isFalse();
        assertThat(response.lines()).hasSize(3);
        // The 2-arg read also defaults the V2 summary on (mock reversal = absent).
        assertThat(response.reversal()).isNull();
    }

    // ------------------------------------------------------------------
    // Slice V2: reversal-aware read (nested summary)
    // ------------------------------------------------------------------

    /** The reversal of {@link #accrualJournal} dated 2026-11-01 (U2 oracle). */
    private PayrollJournal reversalJournal() {
        PayrollJournal journal = accrualJournal("ACCRUAL");
        journal.setId("journal-reversal");
        journal.setJournalDate(LocalDate.parse("2026-11-01"));
        journal.setNarration("Payroll journal period 2026-10 run run-1 — Accrual basis"
                + " — Reversal of journal-accrual");
        journal.setReversesJournalId("journal-accrual");
        return journal;
    }

    /** Stubs the original (+lines) and a present reversal for the V2 read tests. */
    private void stubOriginalWithReversal() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(octoberRun("PAID")));
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(accrualJournal("ACCRUAL")));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, "journal-accrual")).thenReturn(accrualLines());
        when(journalRepository.findByTenantIdAndReversesJournalId(TENANT, "journal-accrual"))
                .thenReturn(Optional.of(reversalJournal()));
    }

    @Test
    void getWithIncludeReversalCarriesNestedSummaryAndOriginalLinesOnly() {
        stubOriginalWithReversal();

        PayrollJournalResponse response = service.getJournalForRun(TENANT, RUN_ID, true);

        assertThat(response.id()).isEqualTo("journal-accrual");
        assertThat(response.isReversal()).isFalse();
        assertThat(response.lines()).hasSize(3);
        assertThat(response.reversal()).isNotNull();
        assertThat(response.reversal().id()).isEqualTo("journal-reversal");
        assertThat(response.reversal().journalDate()).isEqualTo(LocalDate.parse("2026-11-01"));
        assertThat(response.reversal().narration()).endsWith("Reversal of journal-accrual");
        assertThat(response.reversal().totalDebit()).isEqualByComparingTo("76075");
        assertThat(response.reversal().totalCredit()).isEqualByComparingTo("76075");
        verify(journalRepository).findByTenantIdAndReversesJournalId(TENANT, "journal-accrual");
    }

    @Test
    void getTwoArgDefaultsIncludeReversalOn() {
        stubOriginalWithReversal();

        PayrollJournalResponse response = service.getJournalForRun(TENANT, RUN_ID);

        assertThat(response.reversal()).isNotNull();
        assertThat(response.reversal().id()).isEqualTo("journal-reversal");
    }

    @Test
    void getWithoutIncludeReversalOmitsSummaryAndSkipsLookup() {
        stubOriginalWithReversal();

        PayrollJournalResponse response = service.getJournalForRun(TENANT, RUN_ID, false);

        assertThat(response.id()).isEqualTo("journal-accrual");
        assertThat(response.reversal()).isNull();
        verify(journalRepository, never()).findByTenantIdAndReversesJournalId(any(), any());
    }

    @Test
    void getWithIncludeReversalButNoReversalCarriesNullSummary() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(octoberRun("PAID")));
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(accrualJournal("ACCRUAL")));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, "journal-accrual")).thenReturn(accrualLines());
        when(journalRepository.findByTenantIdAndReversesJournalId(TENANT, "journal-accrual"))
                .thenReturn(Optional.empty());

        PayrollJournalResponse response = service.getJournalForRun(TENANT, RUN_ID, true);

        assertThat(response.reversal()).isNull();
        assertThat(response.lines()).hasSize(3);
    }

    @Test
    void getReversalJournalForRunReturnsMirroredReversalWithLines() {
        stubOriginalWithReversal();
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, "journal-reversal")).thenReturn(List.of(
                journalLine("line-r1", "journal-reversal", "SALARY_EXPENSE", "0", "50000",
                        "BASIC", null, 1)));

        Optional<PayrollJournalResponse> response = service.getReversalJournalForRun(TENANT, RUN_ID);

        assertThat(response).isPresent();
        assertThat(response.get().id()).isEqualTo("journal-reversal");
        assertThat(response.get().isReversal()).isTrue();
        assertThat(response.get().reversesJournalId()).isEqualTo("journal-accrual");
        assertThat(response.get().journalDate()).isEqualTo(LocalDate.parse("2026-11-01"));
        assertThat(response.get().reversal()).isNull();
        assertThat(response.get().lines()).hasSize(1);
        assertThat(response.get().lines().get(0).credit()).isEqualByComparingTo("50000");
    }

    @Test
    void getReversalJournalForRunEmptyWhenOriginalNeverReversed() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(octoberRun("PAID")));
        when(journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(TENANT, RUN_ID))
                .thenReturn(Optional.of(accrualJournal("ACCRUAL")));
        when(journalRepository.findByTenantIdAndReversesJournalId(TENANT, "journal-accrual"))
                .thenReturn(Optional.empty());

        assertThat(service.getReversalJournalForRun(TENANT, RUN_ID)).isEmpty();
    }

    // ------------------------------------------------------------------
    // Slice V2: date-range export (listJournalsBetween)
    // ------------------------------------------------------------------

    private PayrollJournal rangeJournal(String id, String runId, String date, String timing,
                                        String reversesJournalId) {
        PayrollJournal journal = new PayrollJournal();
        journal.setId(id);
        journal.setTenantId(TENANT);
        journal.setPayrollRunId(runId);
        journal.setJournalDate(LocalDate.parse(date));
        journal.setNarration("Narration " + id);
        journal.setTotalDebit(bd("100"));
        journal.setTotalCredit(bd("100"));
        journal.setStatus("POSTED");
        journal.setTiming(timing);
        journal.setReversesJournalId(reversesJournalId);
        return journal;
    }

    private void stubRunPeriod(String runId, int month, int year) {
        PayrollRun run = run("PAID", month, year, null);
        run.setId(runId);
        when(runRepository.findByTenantIdAndId(TENANT, runId)).thenReturn(Optional.of(run));
    }

    @Test
    void rangeExportIncludesBothBoundaryDatesWithRunPeriodAndReversalFlag() {
        LocalDate from = LocalDate.parse("2026-10-31");
        LocalDate to = LocalDate.parse("2026-11-01");
        // Repo contract: BETWEEN inclusive on both ends, date+created order.
        when(journalRepository.findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(
                TENANT, from, to)).thenReturn(List.of(
                rangeJournal("journal-accrual", RUN_ID, "2026-10-31", "ACCRUAL", null),
                rangeJournal("journal-reversal", RUN_ID, "2026-11-01", "ACCRUAL", "journal-accrual")));
        stubRunPeriod(RUN_ID, 10, 2026);
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, "journal-accrual")).thenReturn(List.of(
                journalLine("lr-1", "journal-accrual", "SALARY_EXPENSE", "50000", "0", "BASIC", null, 1),
                journalLine("lr-2", "journal-accrual", "SALARY_PAYABLE_NET", "0", "57800", null, null, 2)));
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, "journal-reversal")).thenReturn(List.of(
                journalLine("lr-3", "journal-reversal", "SALARY_EXPENSE", "0", "50000", "BASIC", null, 1)));

        List<PayrollJournalExportRow> rows =
                service.listJournalsBetween(TENANT, from, to, null, true);

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).journalDate()).isEqualTo(from);
        assertThat(rows.get(0).runPeriod()).isEqualTo("2026-10");
        assertThat(rows.get(0).narration()).isEqualTo("Narration journal-accrual");
        assertThat(rows.get(0).timing()).isEqualTo("ACCRUAL");
        assertThat(rows.get(0).isReversal()).isFalse();
        assertThat(rows.get(0).accountCode()).isEqualTo("SALARY_EXPENSE");
        assertThat(rows.get(0).debit()).isEqualByComparingTo("50000");
        assertThat(rows.get(0).componentKey()).isEqualTo("BASIC");
        assertThat(rows.get(0).employeeId()).isNull();
        // Reversal dated exactly `to`, runPeriod still the SOURCE run's period.
        assertThat(rows.get(2).journalDate()).isEqualTo(to);
        assertThat(rows.get(2).runPeriod()).isEqualTo("2026-10");
        assertThat(rows.get(2).isReversal()).isTrue();
        assertThat(rows.get(2).credit()).isEqualByComparingTo("50000");
        verify(journalRepository)
                .findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(TENANT, from, to);
    }

    @Test
    void rangeExportWithoutReversalsUsesOriginalsOnlyFinder() {
        LocalDate from = LocalDate.parse("2026-10-31");
        LocalDate to = LocalDate.parse("2026-11-01");
        when(journalRepository
                .findByTenantIdAndJournalDateBetweenAndReversesJournalIdIsNullOrderByJournalDateAscCreatedAtAsc(
                        TENANT, from, to))
                .thenReturn(List.of(
                        rangeJournal("journal-accrual", RUN_ID, "2026-10-31", "ACCRUAL", null)));
        stubRunPeriod(RUN_ID, 10, 2026);
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, "journal-accrual")).thenReturn(accrualLines());

        List<PayrollJournalExportRow> rows =
                service.listJournalsBetween(TENANT, from, to, null, false);

        assertThat(rows).hasSize(3);
        assertThat(rows).allSatisfy(row -> assertThat(row.isReversal()).isFalse());
        verify(journalRepository)
                .findByTenantIdAndJournalDateBetweenAndReversesJournalIdIsNullOrderByJournalDateAscCreatedAtAsc(
                        TENANT, from, to);
        verify(journalRepository, never())
                .findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(any(), any(), any());
    }

    @Test
    void rangeExportTimingFilterKeepsOnlyMatchingBasis() {
        LocalDate from = LocalDate.parse("2026-10-01");
        LocalDate to = LocalDate.parse("2026-11-30");
        when(journalRepository.findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(
                TENANT, from, to)).thenReturn(List.of(
                rangeJournal("j-accrual", RUN_ID, "2026-10-31", "ACCRUAL", null),
                rangeJournal("j-cash", "run-2", "2026-11-05", "CASH", null),
                rangeJournal("j-legacy", "run-2", "2026-11-06", null, null)));
        stubRunPeriod(RUN_ID, 10, 2026);
        stubRunPeriod("run-2", 11, 2026);
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(any(), any()))
                .thenAnswer(inv -> List.of(journalLine("line-x", inv.getArgument(1),
                        "SALARY_EXPENSE", "100", "0", "BASIC", null, 1)));

        List<PayrollJournalExportRow> accrualRows = service.listJournalsBetween(
                TENANT, from, to, JournalTiming.ACCRUAL, true);
        assertThat(accrualRows).hasSize(1);
        assertThat(accrualRows.get(0).narration()).isEqualTo("Narration j-accrual");
        assertThat(accrualRows.get(0).runPeriod()).isEqualTo("2026-10");

        // Legacy unstamped timing normalises to CASH, so it joins the CASH filter.
        List<PayrollJournalExportRow> cashRows = service.listJournalsBetween(
                TENANT, from, to, JournalTiming.CASH, true);
        assertThat(cashRows).hasSize(2);
        assertThat(cashRows).allSatisfy(row -> assertThat(row.timing()).isEqualTo("CASH"));
        assertThat(cashRows.get(0).runPeriod()).isEqualTo("2026-11");

        assertThat(service.listJournalsBetween(TENANT, from, to, null, true)).hasSize(3);
    }

    @Test
    void rangeExportSpanOf366DaysAllowed367Rejected400() {
        LocalDate from = LocalDate.parse("2026-01-01");
        when(journalRepository.findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(
                eq(TENANT), eq(from), eq(LocalDate.parse("2027-01-02"))))
                .thenReturn(List.of());

        // 2026-01-01 → 2027-01-02 is exactly 366 days: allowed.
        assertThat(service.listJournalsBetween(
                TENANT, from, LocalDate.parse("2027-01-02"), null, true)).isEmpty();

        // One day more (367) is the documented cap breach.
        assertThatThrownBy(() -> service.listJournalsBetween(
                TENANT, from, LocalDate.parse("2027-01-03"), null, true))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
    }

    @Test
    void rangeExportFromAfterToIs400AndNeverQueries() {
        assertThatThrownBy(() -> service.listJournalsBetween(
                TENANT, LocalDate.parse("2026-11-01"), LocalDate.parse("2026-10-31"), null, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        verify(journalRepository, never()).findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(
                any(), any(), any());
    }

    @Test
    void rangeExportMissingDatesIs400AndNeverQueries() {
        assertThatThrownBy(() -> service.listJournalsBetween(
                TENANT, null, LocalDate.parse("2026-10-31"), null, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        assertThatThrownBy(() -> service.listJournalsBetween(
                TENANT, LocalDate.parse("2026-10-01"), null, null, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        verify(journalRepository, never()).findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(
                any(), any(), any());
    }

    @Test
    void rangeExportSameDayRangeAllowedAndEmptyRangeIsEmpty() {
        LocalDate day = LocalDate.parse("2026-10-31");
        when(journalRepository
                .findByTenantIdAndJournalDateBetweenAndReversesJournalIdIsNullOrderByJournalDateAscCreatedAtAsc(
                        TENANT, day, day))
                .thenReturn(List.of());

        assertThat(service.listJournalsBetween(TENANT, day, day, null, false)).isEmpty();
        verify(journalLineRepository, never()).findByTenantIdAndJournalIdOrderBySortOrderAsc(any(), any());
    }

    @Test
    void rangeExportRunPeriodNullWhenSourceRunGone() {
        LocalDate from = LocalDate.parse("2026-10-01");
        LocalDate to = LocalDate.parse("2026-10-31");
        when(journalRepository.findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(
                TENANT, from, to)).thenReturn(List.of(
                rangeJournal("j-orphan", "run-gone", "2026-10-31", "ACCRUAL", null)));
        when(runRepository.findByTenantIdAndId(TENANT, "run-gone")).thenReturn(Optional.empty());
        when(journalLineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(
                TENANT, "j-orphan")).thenReturn(List.of(
                journalLine("line-o", "j-orphan", "SALARY_EXPENSE", "100", "0", "BASIC", null, 1)));

        List<PayrollJournalExportRow> rows = service.listJournalsBetween(TENANT, from, to, null, true);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).runPeriod()).isNull();
    }
}
