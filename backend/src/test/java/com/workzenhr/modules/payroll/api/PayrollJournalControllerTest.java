package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.api.PayrollGlConfigController.GlConfigRequest;
import com.workzenhr.modules.payroll.application.JournalTiming;
import com.workzenhr.modules.payroll.application.PayrollGlConfigResponse;
import com.workzenhr.modules.payroll.application.PayrollJournalExportRow;
import com.workzenhr.modules.payroll.application.PayrollJournalLineResponse;
import com.workzenhr.modules.payroll.application.PayrollJournalResponse;
import com.workzenhr.modules.payroll.application.PayrollJournalReversalResponse;
import com.workzenhr.modules.payroll.application.PayrollJournalService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * T10 controller shell tests: the {@code ?timing=} parse (absent = config
 * default via null, CASH/ACCRUAL case-insensitive, anything else a stable
 * 400 before the service is touched) and the gl-config GET/PUT gates
 * (read {@code payroll:read_all}, write {@code payroll:process}). The
 * provider mock only answers for the exact permission strings, so a wrong
 * gate constant fails loudly (null actor). Slice U2 pins the
 * reverse-accrual POST gate/delegation the same way.
 */
class PayrollJournalControllerTest {

    static final String TENANT = "tenant-a";
    static final String RUN_ID = "run-1";

    final PayrollJournalService journalService = mock(PayrollJournalService.class);
    final CurrentUserProvider provider = mock(CurrentUserProvider.class);
    final CurrentUser actor = new CurrentUser("user-1", TENANT, "hr@acme.test", "Hr", "ADMIN",
            "ACTIVE", null, false, List.of("*"), SessionScope.TENANT);
    final PayrollJournalResponse sampleJournal = new PayrollJournalResponse("j-1", RUN_ID,
            LocalDate.parse("2026-10-31"), "Payroll journal period 2026-10 run run-1 — Accrual basis",
            new BigDecimal("76075"), new BigDecimal("76075"), "hr@acme.test", "POSTED", "ACCRUAL",
            LocalDateTime.parse("2026-11-05T10:00:00"), List.of());
    final PayrollGlConfigResponse sampleConfig =
            new PayrollGlConfigResponse("2100-NET-PAY-CLEARING", "Net pay clearing (bank)", true);

    PayrollJournalController journalController() {
        when(provider.requireTenantUser("payroll:process")).thenReturn(actor);
        when(provider.requireTenantUser("payroll:read_all")).thenReturn(actor);
        return new PayrollJournalController(journalService, provider);
    }

    PayrollGlConfigController glConfigController() {
        when(provider.requireTenantUser("payroll:process")).thenReturn(actor);
        when(provider.requireTenantUser("payroll:read_all")).thenReturn(actor);
        return new PayrollGlConfigController(journalService, provider);
    }

    @Test
    void generateWithAccrualTimingPassesEnumToService() {
        when(journalService.generateJournalForRun(TENANT, "hr@acme.test", RUN_ID, false,
                JournalTiming.ACCRUAL)).thenReturn(sampleJournal);

        var response = journalController().generateJournal(RUN_ID, false, "ACCRUAL");

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isEqualTo(sampleJournal);
        verify(journalService).generateJournalForRun(TENANT, "hr@acme.test", RUN_ID, false,
                JournalTiming.ACCRUAL);
    }

    @Test
    void generateTimingIsCaseInsensitive() {
        when(journalService.generateJournalForRun(TENANT, "hr@acme.test", RUN_ID, true,
                JournalTiming.CASH)).thenReturn(sampleJournal);

        journalController().generateJournal(RUN_ID, true, "cash");

        verify(journalService).generateJournalForRun(TENANT, "hr@acme.test", RUN_ID, true,
                JournalTiming.CASH);
    }

    @Test
    void generateWithoutTimingPassesNullForConfigDefault() {
        when(journalService.generateJournalForRun(eq(TENANT), eq("hr@acme.test"), eq(RUN_ID),
                eq(false), isNull())).thenReturn(sampleJournal);

        journalController().generateJournal(RUN_ID, false, null);

        verify(journalService).generateJournalForRun(TENANT, "hr@acme.test", RUN_ID, false, null);
    }

    @Test
    void generateWithBlankTimingPassesNullForConfigDefault() {
        when(journalService.generateJournalForRun(eq(TENANT), eq("hr@acme.test"), eq(RUN_ID),
                eq(false), isNull())).thenReturn(sampleJournal);

        journalController().generateJournal(RUN_ID, false, "  ");

        verify(journalService).generateJournalForRun(TENANT, "hr@acme.test", RUN_ID, false, null);
    }

    @Test
    void generateWithInvalidTimingIs400AndNeverReachesService() {
        assertThatThrownBy(() -> journalController().generateJournal(RUN_ID, false, "WEEKLY"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.errorCode()).isEqualTo("VALIDATION_FAILED");
                });
        verify(journalService, never()).generateJournalForRun(any(), any(), any(), anyBoolean(), any());
    }

    // ------------------------------------------------------------------
    // Slice U2: POST /{runId}/journal/reverse-accrual
    // ------------------------------------------------------------------

    @Test
    void reverseAccrualDelegatesWithProcessGateAndReturnsReversal() {
        PayrollJournalResponse reversalJournal = new PayrollJournalResponse("j-reversal", RUN_ID,
                LocalDate.parse("2026-11-01"),
                "Payroll journal period 2026-10 run run-1 — Accrual basis — Reversal of j-1",
                new BigDecimal("76075"), new BigDecimal("76075"), "hr@acme.test", "POSTED", "ACCRUAL",
                LocalDateTime.parse("2026-11-05T10:00:00"), List.of(), "j-1", true);
        when(journalService.reverseAccrualJournalForRun(TENANT, "hr@acme.test", RUN_ID))
                .thenReturn(reversalJournal);

        var response = journalController().reverseAccrualJournal(RUN_ID);

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isEqualTo(reversalJournal);
        assertThat(response.data().reversesJournalId()).isEqualTo("j-1");
        assertThat(response.data().isReversal()).isTrue();
        verify(journalService).reverseAccrualJournalForRun(TENANT, "hr@acme.test", RUN_ID);
    }

    @Test
    void reverseAccrualWithoutProcessPermissionRefusesBeforeService() {
        when(provider.requireTenantUser("payroll:process"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:process"));
        PayrollJournalController controller = new PayrollJournalController(journalService, provider);

        assertThatThrownBy(() -> controller.reverseAccrualJournal(RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
        verify(journalService, never()).reverseAccrualJournalForRun(any(), any(), any());
    }

    @Test
    void getGlConfigDelegatesWithReadGate() {
        when(journalService.getGlConfig(TENANT)).thenReturn(sampleConfig);

        var response = glConfigController().getGlConfig();

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isEqualTo(sampleConfig);
        verify(journalService).getGlConfig(TENANT);
    }

    @Test
    void putGlConfigDelegatesWithProcessGate() {
        when(journalService.upsertGlConfig(TENANT, "2100-NET-PAY-CLEARING",
                "Net pay clearing (bank)", true)).thenReturn(sampleConfig);

        var response = glConfigController().putGlConfig(
                new GlConfigRequest("2100-NET-PAY-CLEARING", "Net pay clearing (bank)", true));

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isEqualTo(sampleConfig);
        verify(journalService).upsertGlConfig(TENANT, "2100-NET-PAY-CLEARING",
                "Net pay clearing (bank)", true);
    }

    @Test
    void putGlConfigWithoutProcessPermissionRefusesBeforeService() {
        when(provider.requireTenantUser("payroll:process"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:process"));
        PayrollGlConfigController controller = new PayrollGlConfigController(journalService, provider);

        assertThatThrownBy(() -> controller.putGlConfig(new GlConfigRequest("X", null, false)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
        verify(journalService, never()).upsertGlConfig(any(), any(), any(), any());
    }

    // ------------------------------------------------------------------
    // Slice V2: reversal-aware GET /runs/{runId}/journal
    // ------------------------------------------------------------------

    private PayrollJournalResponse journalWithReversalSummary() {
        PayrollJournalReversalResponse reversal = new PayrollJournalReversalResponse("j-reversal",
                LocalDate.parse("2026-11-01"),
                "Payroll journal period 2026-10 run run-1 — Accrual basis — Reversal of j-1",
                new BigDecimal("76075"), new BigDecimal("76075"));
        return new PayrollJournalResponse("j-1", RUN_ID,
                LocalDate.parse("2026-10-31"), "Payroll journal period 2026-10 run run-1 — Accrual basis",
                new BigDecimal("76075"), new BigDecimal("76075"), "hr@acme.test", "POSTED", "ACCRUAL",
                LocalDateTime.parse("2026-11-05T10:00:00"), List.of(), null, false, reversal);
    }

    @Test
    void getJournalWithIncludeReversalDelegatesAndReturnsNestedSummary() {
        PayrollJournalResponse withReversal = journalWithReversalSummary();
        when(journalService.getJournalForRun(TENANT, RUN_ID, true)).thenReturn(withReversal);

        var response = journalController().getJournal(RUN_ID, true);

        assertThat(response.success()).isTrue();
        assertThat(response.data().reversal()).isNotNull();
        assertThat(response.data().reversal().id()).isEqualTo("j-reversal");
        assertThat(response.data().reversal().journalDate()).isEqualTo(LocalDate.parse("2026-11-01"));
        assertThat(response.data().id()).isEqualTo("j-1");
        verify(journalService).getJournalForRun(TENANT, RUN_ID, true);
    }

    @Test
    void getJournalWithIncludeReversalFalseDelegatesFalse() {
        when(journalService.getJournalForRun(TENANT, RUN_ID, false)).thenReturn(sampleJournal);

        var response = journalController().getJournal(RUN_ID, false);

        assertThat(response.data().reversal()).isNull();
        verify(journalService).getJournalForRun(TENANT, RUN_ID, false);
    }

    @Test
    void getJournalLegacyOneArgDefaultsIncludeReversalTrue() {
        when(journalService.getJournalForRun(TENANT, RUN_ID, true))
                .thenReturn(journalWithReversalSummary());

        var response = journalController().getJournal(RUN_ID);

        assertThat(response.data().reversal()).isNotNull();
        verify(journalService).getJournalForRun(TENANT, RUN_ID, true);
    }

    // ------------------------------------------------------------------
    // Slice V2: per-run CSV export (?includeReversal + isReversal column)
    // ------------------------------------------------------------------

    private PayrollJournalLineResponse exportLine(String id, String journalId, String accountCode,
                                                  String debit, String credit, String componentKey,
                                                  String employeeId, int sortOrder) {
        return new PayrollJournalLineResponse(id, journalId, accountCode, accountCode + " name",
                new BigDecimal(debit), new BigDecimal(credit), componentKey, employeeId, sortOrder);
    }

    private PayrollJournalResponse journalWithOneLine() {
        return new PayrollJournalResponse("j-1", RUN_ID,
                LocalDate.parse("2026-10-31"), "Payroll journal period 2026-10 run run-1 — Accrual basis",
                new BigDecimal("76075"), new BigDecimal("76075"), "hr@acme.test", "POSTED", "ACCRUAL",
                LocalDateTime.parse("2026-11-05T10:00:00"),
                List.of(exportLine("line-1", "j-1", "SALARY_EXPENSE", "50000", "0", "BASIC", null, 1)));
    }

    private PayrollJournalResponse reversalWithOneLine() {
        return new PayrollJournalResponse("j-reversal", RUN_ID,
                LocalDate.parse("2026-11-01"),
                "Payroll journal period 2026-10 run run-1 — Accrual basis — Reversal of j-1",
                new BigDecimal("76075"), new BigDecimal("76075"), "hr@acme.test", "POSTED", "ACCRUAL",
                LocalDateTime.parse("2026-11-05T10:00:00"),
                List.of(exportLine("line-r1", "j-reversal", "SALARY_EXPENSE", "0", "50000",
                        "BASIC", null, 1)),
                "j-1", true);
    }

    @Test
    void perRunExportWithIncludeReversalAppendsReversalLinesAfterOriginals() {
        when(journalService.getJournalForRun(TENANT, RUN_ID, false)).thenReturn(journalWithOneLine());
        when(journalService.getReversalJournalForRun(TENANT, RUN_ID))
                .thenReturn(Optional.of(reversalWithOneLine()));

        var response = journalController().exportJournal(RUN_ID, true);
        String csv = (String) response.getBody();

        assertThat(csv).startsWith(
                "journalDate,accountCode,accountName,debit,credit,componentKey,employeeId,isReversal\r\n");
        assertThat(csv).contains("2026-10-31,SALARY_EXPENSE,SALARY_EXPENSE name,50000,0,BASIC,,false");
        assertThat(csv).contains("2026-11-01,SALARY_EXPENSE,SALARY_EXPENSE name,0,50000,BASIC,,true");
        assertThat(csv.indexOf("2026-10-31")).isLessThan(csv.indexOf("2026-11-01"));
        verify(journalService).getReversalJournalForRun(TENANT, RUN_ID);
    }

    @Test
    void perRunExportWithoutIncludeReversalHasIsReversalColumnButNoReversalLines() {
        when(journalService.getJournalForRun(TENANT, RUN_ID, false)).thenReturn(journalWithOneLine());

        var response = journalController().exportJournal(RUN_ID, false);
        String csv = (String) response.getBody();

        assertThat(csv).contains(",isReversal\r\n");
        assertThat(csv).contains("2026-10-31,SALARY_EXPENSE");
        assertThat(csv).doesNotContain(",true");
        verify(journalService, never()).getReversalJournalForRun(any(), any());
    }

    @Test
    void perRunExportLegacyOneArgDefaultsToOriginalsOnly() {
        when(journalService.getJournalForRun(TENANT, RUN_ID, false)).thenReturn(journalWithOneLine());

        String csv = (String) journalController().exportJournal(RUN_ID).getBody();

        assertThat(csv).doesNotContain(",true");
        verify(journalService, never()).getReversalJournalForRun(any(), any());
    }

    // ------------------------------------------------------------------
    // Slice V2: date-range CSV export (GET /journals/export)
    // ------------------------------------------------------------------

    @Test
    void rangeExportDelegatesParsedDatesAndTimingAndMapsColumns() {
        List<PayrollJournalExportRow> rows = List.of(
                new PayrollJournalExportRow(LocalDate.parse("2026-10-31"), "2026-10",
                        "Payroll journal Oct", "SALARY_EXPENSE", "Salary expense",
                        new BigDecimal("50000"), new BigDecimal("0"), "BASIC", null,
                        "ACCRUAL", false),
                new PayrollJournalExportRow(LocalDate.parse("2026-11-01"), "2026-10",
                        "Payroll journal Oct reversal", "SALARY_EXPENSE", "Salary expense",
                        new BigDecimal("0"), new BigDecimal("50000"), "BASIC", "emp-1",
                        "ACCRUAL", true));
        when(journalService.listJournalsBetween(TENANT, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2026-11-30"), JournalTiming.ACCRUAL, true)).thenReturn(rows);

        var response = journalController().exportJournals(
                "2026-10-01", "2026-11-30", "accrual", true);
        String csv = (String) response.getBody();

        assertThat(csv).startsWith("journalDate,runPeriod,narration,accountCode,accountName,"
                + "debit,credit,componentKey,employeeId,timing,isReversal\r\n");
        assertThat(csv).contains("2026-10-31,2026-10,Payroll journal Oct,SALARY_EXPENSE,"
                + "Salary expense,50000,0,BASIC,,ACCRUAL,false");
        assertThat(csv).contains("2026-11-01,2026-10,Payroll journal Oct reversal,SALARY_EXPENSE,"
                + "Salary expense,0,50000,BASIC,emp-1,ACCRUAL,true");
        verify(journalService).listJournalsBetween(TENANT, LocalDate.parse("2026-10-01"),
                LocalDate.parse("2026-11-30"), JournalTiming.ACCRUAL, true);
    }

    @Test
    void rangeExportBlankTimingPassesNullFilter() {
        when(journalService.listJournalsBetween(eq(TENANT), eq(LocalDate.parse("2026-10-01")),
                eq(LocalDate.parse("2026-10-31")), isNull(), eq(false))).thenReturn(List.of());

        var response = journalController().exportJournals("2026-10-01", "2026-10-31", null, false);

        assertThat((String) response.getBody()).contains("journalDate,runPeriod");
        verify(journalService).listJournalsBetween(eq(TENANT), any(), any(), isNull(), eq(false));
    }

    @Test
    void rangeExportInvalidFromDateIs400AndNeverReachesService() {
        assertThatThrownBy(() -> journalController().exportJournals(
                "01/10/2026", "2026-10-31", null, false))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.errorCode()).isEqualTo("VALIDATION_FAILED");
                });
        verify(journalService, never()).listJournalsBetween(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void rangeExportMissingToDateIs400AndNeverReachesService() {
        assertThatThrownBy(() -> journalController().exportJournals(
                "2026-10-01", null, null, false))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.errorCode()).isEqualTo("VALIDATION_FAILED");
                });
        verify(journalService, never()).listJournalsBetween(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void rangeExportInvalidTimingIs400AndNeverReachesService() {
        assertThatThrownBy(() -> journalController().exportJournals(
                "2026-10-01", "2026-10-31", "WEEKLY", false))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.errorCode()).isEqualTo("VALIDATION_FAILED");
                });
        verify(journalService, never()).listJournalsBetween(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void rangeExportOverCapRangeSurfacesService400() {
        // The 366-day cap itself is enforced in the service (tested there);
        // the controller must surface its stable 400 unchanged.
        when(journalService.listJournalsBetween(TENANT, LocalDate.parse("2026-01-01"),
                LocalDate.parse("2027-01-03"), null, false))
                .thenThrow(new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Journal export range exceeds the maximum of 366 days; narrow the range."));

        assertThatThrownBy(() -> journalController().exportJournals(
                "2026-01-01", "2027-01-03", null, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        verify(journalService).listJournalsBetween(TENANT, LocalDate.parse("2026-01-01"),
                LocalDate.parse("2027-01-03"), null, false);
    }

    @Test
    void rangeExportWithoutReadPermissionRefusesBeforeService() {
        when(provider.requireTenantUser("payroll:read_all"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:read_all"));
        PayrollJournalController controller = new PayrollJournalController(journalService, provider);

        assertThatThrownBy(() -> controller.exportJournals(
                "2026-10-01", "2026-10-31", null, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
        verify(journalService, never()).listJournalsBetween(any(), any(), any(), any(), anyBoolean());
    }
}
