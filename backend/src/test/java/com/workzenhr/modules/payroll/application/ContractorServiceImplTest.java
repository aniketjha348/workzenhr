package com.workzenhr.modules.payroll.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollContractor;
import com.workzenhr.modules.payroll.domain.PayrollContractorPayslip;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorPayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Contractor master + payslip generation (Wave R4 foundation; Wave S2 adds
 * per-run idempotency, tenant payslip reads and the portal-token self-view):
 * tenant scoping on every read/write, CRUD gates live in the controller,
 * bank account reduced to last-4 in responses, generate is idempotent per
 * (tenant, contractor, RUN) — a second run for the same period still
 * generates — ended contractors are excluded, and portal tokens are stored
 * as SHA-256 hashes only (mint returns raw once, rotate burns the old one).
 */
class ContractorServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String ACTOR = "payroll-admin@example.com";

    private final PayrollContractorRepository contractorRepository = mock(PayrollContractorRepository.class);
    private final PayrollContractorPayslipRepository payslipRepository = mock(PayrollContractorPayslipRepository.class);
    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);

    private ContractorServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ContractorServiceImpl(contractorRepository, payslipRepository, runRepository);
        when(contractorRepository.save(any(PayrollContractor.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(payslipRepository.save(any(PayrollContractorPayslip.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private static ContractorCreateRequest createRequest(String code, String tdsSection) {
        return new ContractorCreateRequest(
                code, "Asha Consultant", "asha@example.com", "9812345678", "ABCDE1234F",
                "123456789012", "SBIN0123456", "State Bank of India",
                new BigDecimal("100000"), "BANK_TRANSFER", tdsSection, null,
                false, false, null, null,
                "dept-ops", "des-consultant", "emp-manager",
                LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31),
                "asha.portal@example.com");
    }

    private static PayrollContractor contractor(String id, String status, String payRate, String tdsSection) {
        PayrollContractor c = new PayrollContractor();
        c.setId(id);
        c.setTenantId(TENANT);
        c.setContractorCode("C-" + id);
        c.setName("Contractor " + id);
        c.setPayRateMonthly(payRate == null ? null : new BigDecimal(payRate));
        c.setTdsSection(tdsSection);
        c.setStatus(status);
        return c;
    }

    private static PayrollRun run(String id, int month, int year) {
        PayrollRun r = new PayrollRun(id);
        r.setTenantId(TENANT);
        r.setPeriodMonth(month);
        r.setPeriodYear(year);
        return r;
    }

    // --- CRUD scoping + derivation ---

    @Test
    void createDerivesBankLast4AndResponseNeverCarriesFullAccountNumber() {
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "C-1")).thenReturn(false);

        ContractorResponse response = service.createContractorForActor(
                TENANT, ACTOR, createRequest("C-1", "TECHNICAL_194J"));

        assertEquals(TENANT, response.tenantId());
        assertEquals("C-1", response.contractorCode());
        assertEquals("9012", response.bankAccountLast4());
        // ContractorResponse deliberately has no bankAccountNumber component:
        // the full account number never leaves the service layer.
        assertEquals("ACTIVE", response.status());

        ArgumentCaptor<PayrollContractor> captor = ArgumentCaptor.forClass(PayrollContractor.class);
        verify(contractorRepository).save(captor.capture());
        PayrollContractor saved = captor.getValue();
        assertEquals(TENANT, saved.getTenantId());
        assertEquals("9012", saved.getBankAccountLast4());
        assertEquals("TECHNICAL_194J", saved.getTdsSection());
        assertEquals("ACTIVE", saved.getStatus());
        assertEquals(Boolean.FALSE, saved.getEpfEnabled());
    }

    @Test
    void createDuplicateCodeConflictsWithinTenantOnly() {
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "C-1")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createContractorForActor(TENANT, ACTOR, createRequest("C-1", "NONE")));
        assertEquals(409, ex.status());
        verify(contractorRepository, never()).save(any(PayrollContractor.class));
    }

    @Test
    void createRejectsInvalidTdsSectionAndNegativePayRate() {
        BusinessException section = assertThrows(BusinessException.class,
                () -> service.createContractorForActor(TENANT, ACTOR, createRequest("C-2", "WHATEVER")));
        assertEquals(400, section.status());

        ContractorCreateRequest badRate = new ContractorCreateRequest(
                "C-3", "X", null, null, null, null, null, null,
                new BigDecimal("-1"), "CASH", "NONE", null, false, false, null, null,
                null, null, null, null, null, null);
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createContractorForActor(TENANT, ACTOR, badRate)).status());
    }

    @Test
    void getIsTenantScopedForeignTenantIs404() {
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-9")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getContractorForActor(TENANT, "c-9"));
        assertEquals(404, ex.status());
        verify(contractorRepository).findByTenantIdAndId(TENANT, "c-9");
    }

    @Test
    void listDefaultsToActiveAndHonoursStatusFilter() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "50000", "NONE");
        when(contractorRepository.findByTenantIdAndStatusOrderByContractorCodeAsc(TENANT, "ACTIVE"))
                .thenReturn(List.of(active));

        List<ContractorResponse> rows = service.listContractorsForActor(TENANT, null);
        assertEquals(1, rows.size());
        assertEquals("c-1", rows.get(0).id());
    }

    @Test
    void endContractSetsEndedAndEndDateAndSecondEndConflicts() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "50000", "NONE");
        active.setContractStart(LocalDate.of(2026, 4, 1));
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));

        ContractorResponse ended = service.endContractForActor(
                TENANT, ACTOR, "c-1", new ContractorEndRequest(LocalDate.of(2026, 11, 30)));
        assertEquals("ENDED", ended.status());
        assertEquals(LocalDate.of(2026, 11, 30), ended.contractEnd());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.endContractForActor(TENANT, ACTOR, "c-1", new ContractorEndRequest(null)));
        assertEquals(409, ex.status());
    }

    // --- generatePayslipsForRun ---

    @Test
    void generateCreatesContractorPayslipForActiveContractor() {
        when(runRepository.findByTenantIdAndId(TENANT, "run-1"))
                .thenReturn(Optional.of(run("run-1", 11, 2026)));
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "TECHNICAL_194J");
        when(contractorRepository.findByTenantIdAndStatusOrderByContractorCodeAsc(TENANT, "ACTIVE"))
                .thenReturn(List.of(active));
        when(payslipRepository.existsByTenantIdAndContractorIdAndPayrollRunId(
                TENANT, "c-1", "run-1")).thenReturn(false);

        ContractorGenerationSummaryResponse summary =
                service.generatePayslipsForRun(TENANT, ACTOR, "run-1");

        assertEquals(1, summary.eligibleCount());
        assertEquals(1, summary.generatedCount());
        assertEquals(0, summary.skippedExistingCount());
        assertEquals(0, new BigDecimal("100000").compareTo(summary.totalGross()));
        assertEquals(0, new BigDecimal("2000").compareTo(summary.totalTds()));
        assertEquals(0, new BigDecimal("98000").compareTo(summary.totalNet()));

        ArgumentCaptor<PayrollContractorPayslip> captor = ArgumentCaptor.forClass(PayrollContractorPayslip.class);
        verify(payslipRepository).save(captor.capture());
        PayrollContractorPayslip payslip = captor.getValue();
        assertEquals(TENANT, payslip.getTenantId());
        assertEquals("c-1", payslip.getContractorId());
        assertEquals("run-1", payslip.getPayrollRunId());
        assertEquals(2026, payslip.getPeriodYear());
        assertEquals(11, payslip.getPeriodMonth());
        assertEquals("PENDING", payslip.getPaymentStatus());
        assertNull(payslip.getPaidDate());
    }

    @Test
    void generateIsIdempotentExistingPayslipForSameRunIsSkipped() {
        when(runRepository.findByTenantIdAndId(TENANT, "run-1"))
                .thenReturn(Optional.of(run("run-1", 11, 2026)));
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "TECHNICAL_194J");
        when(contractorRepository.findByTenantIdAndStatusOrderByContractorCodeAsc(TENANT, "ACTIVE"))
                .thenReturn(List.of(active));
        when(payslipRepository.existsByTenantIdAndContractorIdAndPayrollRunId(
                TENANT, "c-1", "run-1")).thenReturn(true);

        ContractorGenerationSummaryResponse summary =
                service.generatePayslipsForRun(TENANT, ACTOR, "run-1");

        assertEquals(0, summary.generatedCount());
        assertEquals(1, summary.skippedExistingCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(summary.totalGross()));
        verify(payslipRepository, never()).save(any(PayrollContractorPayslip.class));
    }

    @Test
    void generateSecondRunSamePeriodStillGeneratesOffCyclePayout() {
        // REGULAR run-1 already paid Nov 2026; OFF_CYCLE run-2 for the same
        // period must still generate (per-run, not per-period idempotency).
        PayrollRun regular = run("run-1", 11, 2026);
        PayrollRun offCycle = run("run-2", 11, 2026);
        offCycle.setRunType("OFF_CYCLE");
        offCycle.setStatus("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, "run-1")).thenReturn(Optional.of(regular));
        when(runRepository.findByTenantIdAndId(TENANT, "run-2")).thenReturn(Optional.of(offCycle));
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "TECHNICAL_194J");
        when(contractorRepository.findByTenantIdAndStatusOrderByContractorCodeAsc(TENANT, "ACTIVE"))
                .thenReturn(List.of(active));
        when(payslipRepository.existsByTenantIdAndContractorIdAndPayrollRunId(
                TENANT, "c-1", "run-1")).thenReturn(false);
        when(payslipRepository.existsByTenantIdAndContractorIdAndPayrollRunId(
                TENANT, "c-1", "run-2")).thenReturn(false);

        ContractorGenerationSummaryResponse first =
                service.generatePayslipsForRun(TENANT, ACTOR, "run-1");
        ContractorGenerationSummaryResponse second =
                service.generatePayslipsForRun(TENANT, ACTOR, "run-2");

        assertEquals(1, first.generatedCount());
        assertEquals(1, second.generatedCount());
        assertEquals(0, second.skippedExistingCount());
        assertEquals(0, new BigDecimal("100000").compareTo(second.totalGross()));
        verify(payslipRepository, times(2)).save(any(PayrollContractorPayslip.class));
    }

    @Test
    void generateFinalSettlementDraftRunIsAllowedButPaidRunRefused() {
        PayrollRun settlement = run("run-fs", 11, 2026);
        settlement.setRunType("FINAL_SETTLEMENT");
        settlement.setStatus("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, "run-fs")).thenReturn(Optional.of(settlement));
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        when(contractorRepository.findByTenantIdAndStatusOrderByContractorCodeAsc(TENANT, "ACTIVE"))
                .thenReturn(List.of(active));
        when(payslipRepository.existsByTenantIdAndContractorIdAndPayrollRunId(
                TENANT, "c-1", "run-fs")).thenReturn(false);

        ContractorGenerationSummaryResponse summary =
                service.generatePayslipsForRun(TENANT, ACTOR, "run-fs");
        assertEquals(1, summary.generatedCount());

        PayrollRun paid = run("run-paid", 11, 2026);
        paid.setStatus("PAID");
        when(runRepository.findByTenantIdAndId(TENANT, "run-paid")).thenReturn(Optional.of(paid));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.generatePayslipsForRun(TENANT, ACTOR, "run-paid"));
        assertEquals(409, ex.status());
    }

    @Test
    void generateExcludesEndedContractors() {
        when(runRepository.findByTenantIdAndId(TENANT, "run-1"))
                .thenReturn(Optional.of(run("run-1", 11, 2026)));
        // Only ACTIVE rows are queried; an ENDED contractor never reaches generation.
        when(contractorRepository.findByTenantIdAndStatusOrderByContractorCodeAsc(TENANT, "ACTIVE"))
                .thenReturn(List.of());

        ContractorGenerationSummaryResponse summary =
                service.generatePayslipsForRun(TENANT, ACTOR, "run-1");

        assertEquals(0, summary.eligibleCount());
        assertEquals(0, summary.generatedCount());
        verify(payslipRepository, never()).save(any(PayrollContractorPayslip.class));
    }

    @Test
    void generateRejectsForeignRun() {
        when(runRepository.findByTenantIdAndId(TENANT, "run-x")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.generatePayslipsForRun(TENANT, ACTOR, "run-x"));
        assertEquals(404, ex.status());
    }

    // --- tenant payslip reads (Wave S2) ---

    private static PayrollContractorPayslip payslip(
            String id, String contractorId, String runId, int month, int year) {
        PayrollContractorPayslip p = new PayrollContractorPayslip();
        p.setId(id);
        p.setTenantId(TENANT);
        p.setContractorId(contractorId);
        p.setPayrollRunId(runId);
        p.setPeriodMonth(month);
        p.setPeriodYear(year);
        p.setGross(new BigDecimal("100000"));
        p.setNet(new BigDecimal("98000"));
        p.setPaymentStatus("PENDING");
        return p;
    }

    @Test
    void listPayslipsForContractorIsTenantScopedAndFiltersByPeriod() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));
        when(payslipRepository
                .findByTenantIdAndContractorIdAndPeriodYearAndPeriodMonthOrderByPeriodYearDescPeriodMonthDesc(
                        TENANT, "c-1", 2026, 11))
                .thenReturn(List.of(payslip("p-1", "c-1", "run-1", 11, 2026)));

        List<ContractorPayslipResponse> rows =
                service.listPayslipsForContractorForActor(TENANT, "c-1", 2026, 11);

        assertEquals(1, rows.size());
        assertEquals("run-1", rows.get(0).payrollRunId());
        assertEquals(11, rows.get(0).periodMonth());
    }

    @Test
    void listPayslipsForContractorForeignContractorIs404AndReadsNothing() {
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-x")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listPayslipsForContractorForActor(TENANT, "c-x", null, null));
        assertEquals(404, ex.status());
        verify(payslipRepository, never())
                .findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(any(), any());
    }

    @Test
    void listPayslipsForContractorMonthWithoutYearIs400() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listPayslipsForContractorForActor(TENANT, "c-1", null, 11));
        assertEquals(400, ex.status());
    }

    @Test
    void listPayslipsForRunIsTenantScopedForeignRunIs404() {
        when(runRepository.findByTenantIdAndId(TENANT, "run-x")).thenReturn(Optional.empty());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listPayslipsForRunForActor(TENANT, "run-x"));
        assertEquals(404, ex.status());

        when(runRepository.findByTenantIdAndId(TENANT, "run-1"))
                .thenReturn(Optional.of(run("run-1", 11, 2026)));
        when(payslipRepository
                .findByTenantIdAndPayrollRunIdOrderByPeriodYearDescPeriodMonthDescContractorIdAsc(
                        TENANT, "run-1"))
                .thenReturn(List.of(payslip("p-1", "c-1", "run-1", 11, 2026)));

        List<ContractorPayslipResponse> rows = service.listPayslipsForRunForActor(TENANT, "run-1");
        assertEquals(1, rows.size());
        assertEquals("c-1", rows.get(0).contractorId());
    }

    // --- portal token (Wave S2) ---

    @Test
    void mintPortalTokenReturnsRawOnceAndStoresOnlyHash() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));

        ContractorPortalTokenResponse minted =
                service.mintPortalTokenForActor(TENANT, ACTOR, "c-1");

        assertEquals("c-1", minted.contractorId());
        assertNotNull(minted.portalToken());
        assertTrue(minted.portalToken().length() >= 43);
        // Only the SHA-256 hex digest is persisted — never the raw token.
        assertEquals(ContractorPortalTokens.hash(minted.portalToken()), active.getPortalTokenHash());
        assertEquals(64, active.getPortalTokenHash().length());
        assertNotEquals(minted.portalToken(), active.getPortalTokenHash());
    }

    @Test
    void portalViewListsOwnPayslipsAndWrongOrBlankTokenIs403() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        String raw = "valid-portal-token-0123456789abcdef";
        active.setPortalTokenHash(ContractorPortalTokens.hash(raw));
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(active));
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash("wrong-token")))
                .thenReturn(Optional.empty());
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "c-1"))
                .thenReturn(List.of(payslip("p-1", "c-1", "run-1", 11, 2026)));

        List<ContractorPayslipResponse> rows = service.listOwnPayslipsByPortalToken(raw, null, null);
        assertEquals(1, rows.size());
        assertEquals("c-1", rows.get(0).contractorId());

        BusinessException wrong = assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalToken("wrong-token", null, null));
        assertEquals(403, wrong.status());

        BusinessException blank = assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalToken("  ", null, null));
        assertEquals(403, blank.status());

        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalToken(null, null, null));
        assertEquals(403, missing.status());
    }

    @Test
    void portalTokenRotationBurnsPreviousToken() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));

        ContractorPortalTokenResponse first = service.mintPortalTokenForActor(TENANT, ACTOR, "c-1");
        String firstHash = active.getPortalTokenHash();
        ContractorPortalTokenResponse second = service.mintPortalTokenForActor(TENANT, ACTOR, "c-1");

        assertNotEquals(first.portalToken(), second.portalToken());
        assertNotEquals(firstHash, active.getPortalTokenHash());
        assertEquals(ContractorPortalTokens.hash(second.portalToken()), active.getPortalTokenHash());

        // After rotation the stored hash is the second token's: the first
        // token's hash no longer resolves to any contractor -> generic 403.
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(first.portalToken())))
                .thenReturn(Optional.empty());
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(second.portalToken())))
                .thenReturn(Optional.of(active));
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "c-1"))
                .thenReturn(List.of(payslip("p-1", "c-1", "run-1", 11, 2026)));

        BusinessException burned = assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalToken(first.portalToken(), null, null));
        assertEquals(403, burned.status());
        assertEquals(1, service.listOwnPayslipsByPortalToken(second.portalToken(), null, null).size());
    }

    // --- portal token expiry (V30) ---

    @Test
    void mintSetsExpiryAboutNinetyDaysAhead() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));

        OffsetDateTime before = OffsetDateTime.now();
        ContractorPortalTokenResponse minted =
                service.mintPortalTokenForActor(TENANT, ACTOR, "c-1");
        OffsetDateTime after = OffsetDateTime.now();

        assertNotNull(minted.portalTokenExpiresAt());
        // now + PORTAL_TOKEN_TTL_DAYS (90), pinned to the mint instant.
        assertTrue(!minted.portalTokenExpiresAt().isBefore(before.plusDays(90)));
        assertTrue(!minted.portalTokenExpiresAt().isAfter(after.plusDays(90)));
        assertEquals(90, ContractorPortalTokens.PORTAL_TOKEN_TTL_DAYS);
        assertEquals(minted.portalTokenExpiresAt(), active.getPortalTokenExpiresAt());

        // Contractor detail exposes the expiry (and never the hash — the
        // response record has no hash component by construction).
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));
        assertEquals(minted.portalTokenExpiresAt(),
                service.getContractorForActor(TENANT, "c-1").portalTokenExpiresAt());
    }

    @Test
    void expiredTokenIs403EvenWhenHashMatches() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        String raw = "expired-portal-token-0123456789abcdef";
        active.setPortalTokenHash(ContractorPortalTokens.hash(raw));
        active.setPortalTokenExpiresAt(OffsetDateTime.now().minusDays(1));
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(active));
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash("wrong-token")))
                .thenReturn(Optional.empty());

        BusinessException expired = assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalToken(raw, null, null));
        assertEquals(403, expired.status());

        // Same generic message as a wrong token — expiry must not leak.
        BusinessException wrong = assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalToken("wrong-token", null, null));
        assertEquals(403, wrong.status());
        assertEquals(wrong.getMessage(), expired.getMessage());

        verify(payslipRepository, never())
                .findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(any(), any());
    }

    @Test
    void legacyTokenWithNullExpiryNeverExpires() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        String raw = "legacy-portal-token-0123456789abcdef";
        active.setPortalTokenHash(ContractorPortalTokens.hash(raw));
        active.setPortalTokenExpiresAt(null); // minted before V30
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(active));
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "c-1"))
                .thenReturn(List.of(payslip("p-1", "c-1", "run-1", 11, 2026)));

        assertEquals(1, service.listOwnPayslipsByPortalToken(raw, null, null).size());
    }

    @Test
    void rotateResetsExpiry() {
        PayrollContractor active = contractor("c-1", "ACTIVE", "100000", "NONE");
        active.setPortalTokenExpiresAt(OffsetDateTime.now().minusDays(30)); // long-expired
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));

        OffsetDateTime before = OffsetDateTime.now();
        ContractorPortalTokenResponse minted =
                service.mintPortalTokenForActor(TENANT, ACTOR, "c-1");
        OffsetDateTime after = OffsetDateTime.now();

        assertTrue(minted.portalTokenExpiresAt().isAfter(before.plusDays(89)));
        assertTrue(!minted.portalTokenExpiresAt().isAfter(after.plusDays(90)));

        // The freshly rotated token works immediately (reset expiry).
        when(contractorRepository.findByPortalTokenHash(
                ContractorPortalTokens.hash(minted.portalToken())))
                .thenReturn(Optional.of(active));
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "c-1"))
                .thenReturn(List.of(payslip("p-1", "c-1", "run-1", 11, 2026)));
        assertEquals(1, service.listOwnPayslipsByPortalToken(minted.portalToken(), null, null).size());
    }
}
