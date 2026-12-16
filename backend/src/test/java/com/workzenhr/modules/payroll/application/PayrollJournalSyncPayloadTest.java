package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollJournal;
import com.workzenhr.modules.payroll.domain.PayrollJournalLine;
import com.workzenhr.modules.payroll.domain.PayrollJournalSyncAttempt;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.infrastructure.PayrollGlConfigRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollJournalLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollJournalRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollJournalSyncAttemptRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Books-sync payload (V34/W1): hash pinning, attempt idempotency and the balance guard. */
class PayrollJournalSyncPayloadTest {

    private static final String TENANT = "tenant-1";
    private static final String JOURNAL = "jrn-1";
    private static final String RUN = "run-1";

    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final PayrollJournalRepository journalRepository = mock(PayrollJournalRepository.class);
    private final PayrollJournalLineRepository lineRepository = mock(PayrollJournalLineRepository.class);
    private final PayrollJournalSyncAttemptRepository syncRepository = mock(PayrollJournalSyncAttemptRepository.class);

    private PayrollJournalServiceImpl service;
    private PayrollJournal journal;

    @BeforeEach
    void setUp() {
        service = new PayrollJournalServiceImpl(runRepository, mock(PayslipRepository.class),
                mock(SalaryComponentRepository.class), journalRepository, lineRepository,
                mock(PayrollGlConfigRepository.class), syncRepository);
        journal = new PayrollJournal();
        journal.setId(JOURNAL);
        journal.setTenantId(TENANT);
        journal.setPayrollRunId(RUN);
        journal.setJournalDate(LocalDate.of(2026, 10, 31));
        journal.setNarration("Payroll journal period 2026-10");
        journal.setTiming("ACCRUAL");
        journal.setTotalDebit(new BigDecimal("30000.00"));
        journal.setTotalCredit(new BigDecimal("30000.00"));
        when(journalRepository.findByTenantIdAndId(TENANT, JOURNAL)).thenReturn(Optional.of(journal));
        PayrollRun run = new PayrollRun();
        run.setId(RUN);
        run.setTenantId(TENANT);
        run.setPeriodYear(2026);
        run.setPeriodMonth(10);
        when(runRepository.findByTenantIdAndId(TENANT, RUN)).thenReturn(Optional.of(run));
        lineRepositoryStub(line(JOURNAL, "SALARY_EXPENSE", "30000.00", "0"),
                line(JOURNAL, "PF_EMPLOYEE_PAYABLE", "0", "1800.00"),
                line(JOURNAL, "SALARY_PAYABLE_NET", "0", "27775.00"),
                line(JOURNAL, "PF_EMPLOYER_PAYABLE", "0", "425.00"));
    }

    private void lineRepositoryStub(PayrollJournalLine... lines) {
        when(lineRepository.findByTenantIdAndJournalIdOrderBySortOrderAsc(TENANT, JOURNAL))
                .thenReturn(List.of(lines));
    }

    private static PayrollJournalLine line(String journalId, String account, String debit, String credit) {
        PayrollJournalLine line = new PayrollJournalLine();
        line.setJournalId(journalId);
        line.setAccountCode(account);
        line.setAccountName(account);
        line.setDebit(new BigDecimal(debit));
        line.setCredit(new BigDecimal(credit));
        return line;
    }

    @Test
    void buildsBooksShapedPayloadWithStableHashAndRecordsOneAttempt() {
        when(syncRepository.findByTenantIdAndJournalIdAndPayloadHash(anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());

        PayrollJournalSyncPayloadResponse response =
                service.buildSyncPayload(TENANT, "hr@acme.test", JOURNAL);

        assertThat(response.alreadySynced()).isFalse();
        assertThat(response.journalId()).isEqualTo(JOURNAL);
        assertThat(response.payloadHash()).hasSize(64).isEqualTo(response.payloadJson() == null ? null
                : com.workzenhr.modules.payroll.calculators.PayrollJournalBooksPayload
                        .sha256Hex(response.payloadJson()));
        assertThat(response.payloadJson()).contains("\"journal_id\":\"" + JOURNAL + "\"")
                .contains("\"reference_number\":\"WZ-jrn1\"")
                .contains("\"run_period\":\"2026-10\"")
                .contains("\"is_inclusive_of_tax\":false");
        ArgumentCaptor<PayrollJournalSyncAttempt> captor =
                ArgumentCaptor.forClass(PayrollJournalSyncAttempt.class);
        verify(syncRepository).save(captor.capture());
        PayrollJournalSyncAttempt saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(TENANT);
        assertThat(saved.getJournalId()).isEqualTo(JOURNAL);
        assertThat(saved.getStatus()).isEqualTo("PREPARED");
        assertThat(saved.getSyncFormat()).isEqualTo("BOOKS_JSON");
        assertThat(saved.getPayloadHash()).isEqualTo(response.payloadHash());
        assertThat(saved.getPayloadSummaryJson()).contains("\"line_count\":4")
                .doesNotContain("account_id");
    }

    @Test
    void identicalPayloadIsNotRecordedTwice() {
        when(syncRepository.findByTenantIdAndJournalIdAndPayloadHash(anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(new PayrollJournalSyncAttempt("attempt-1")));

        PayrollJournalSyncPayloadResponse response =
                service.buildSyncPayload(TENANT, "hr@acme.test", JOURNAL);

        assertThat(response.alreadySynced()).isTrue();
        verify(syncRepository, never()).save(any());
    }

    @Test
    void unbalancedJournalIsRefused409() {
        lineRepositoryStub(line(JOURNAL, "SALARY_EXPENSE", "100.00", "0"),
                line(JOURNAL, "SALARY_PAYABLE_NET", "0", "90.00"));

        assertThatThrownBy(() -> service.buildSyncPayload(TENANT, "hr@acme.test", JOURNAL))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.status()).isEqualTo(409));
        verify(syncRepository, never()).save(any());
    }

    @Test
    void foreignJournalIs404() {
        when(journalRepository.findByTenantIdAndId(TENANT, "jrn-x")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buildSyncPayload(TENANT, "hr@acme.test", "jrn-x"))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.status()).isEqualTo(404));
    }
}
