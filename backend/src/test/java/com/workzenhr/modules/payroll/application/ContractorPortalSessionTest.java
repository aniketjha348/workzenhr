package com.workzenhr.modules.payroll.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollContractor;
import com.workzenhr.modules.payroll.domain.PayrollContractorPayslip;
import com.workzenhr.modules.payroll.domain.PayrollContractorSession;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorPayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorSessionRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Contractor portal sessions (Wave U3/V32): exchange (12h, hash-only,
 * no payslip data, portal token NOT burned), session view (generic 403
 * for unknown/expired/revoked, last-used touch), logout (idempotent
 * revoke), rotation interplay (token view still works after exchange;
 * mint rotation revokes outstanding sessions) and cross-tenant
 * isolation (payslips scoped by the SESSION row's tenant).
 */
class ContractorPortalSessionTest {

    private static final String TENANT = "tenant-1";
    private static final String ACTOR = "payroll-admin@example.com";
    private static final String SESSION_MESSAGE = "Contractor portal session is missing or invalid.";
    private static final String TOKEN_MESSAGE = "Contractor portal token is missing or invalid.";

    private final PayrollContractorRepository contractorRepository = mock(PayrollContractorRepository.class);
    private final PayrollContractorPayslipRepository payslipRepository = mock(PayrollContractorPayslipRepository.class);
    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final PayrollContractorSessionRepository sessionRepository = mock(PayrollContractorSessionRepository.class);

    private ContractorServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ContractorServiceImpl(
                contractorRepository, payslipRepository, runRepository, sessionRepository, null);
        when(contractorRepository.save(any(PayrollContractor.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(sessionRepository.save(any(PayrollContractorSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(payslipRepository.save(any(PayrollContractorPayslip.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private static PayrollContractor contractor(String tenantId, String id, String rawToken,
                                                  OffsetDateTime tokenExpiry) {
        PayrollContractor c = new PayrollContractor();
        c.setId(id);
        c.setTenantId(tenantId);
        c.setContractorCode("C-" + id);
        c.setName("Contractor " + id);
        c.setPayRateMonthly(new BigDecimal("100000"));
        c.setTdsSection("NONE");
        c.setStatus("ACTIVE");
        c.setPortalTokenHash(ContractorPortalTokens.hash(rawToken));
        c.setPortalTokenExpiresAt(tokenExpiry);
        return c;
    }

    private static PayrollContractorSession session(String tenantId, String contractorId, String rawToken,
                                                      OffsetDateTime expiresAt, OffsetDateTime revokedAt) {
        PayrollContractorSession s = new PayrollContractorSession();
        s.setId("s-" + contractorId);
        s.setTenantId(tenantId);
        s.setContractorId(contractorId);
        s.setTokenHash(ContractorPortalTokens.hash(rawToken));
        s.setExpiresAt(expiresAt);
        s.setRevokedAt(revokedAt);
        s.setCreatedAt(OffsetDateTime.now().minusHours(1));
        return s;
    }

    private static PayrollContractorPayslip payslip(String id, String tenantId, String contractorId) {
        PayrollContractorPayslip p = new PayrollContractorPayslip();
        p.setId(id);
        p.setTenantId(tenantId);
        p.setContractorId(contractorId);
        p.setPayrollRunId("run-1");
        p.setPeriodMonth(11);
        p.setPeriodYear(2026);
        p.setGross(new BigDecimal("100000"));
        p.setNet(new BigDecimal("98000"));
        p.setPaymentStatus("PENDING");
        return p;
    }

    // --- exchange ---

    @Test
    void exchangeCreatesTwelveHourSessionStoringOnlyTheHash() {
        String raw = "valid-portal-token-0123456789abcdef";
        PayrollContractor active = contractor(TENANT, "c-1", raw, OffsetDateTime.now().plusDays(30));
        active.setName("Asha Consultant");
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(active));

        OffsetDateTime before = OffsetDateTime.now();
        ContractorSessionExchangeResponse resp = service.exchangePortalSession(raw);
        OffsetDateTime after = OffsetDateTime.now();

        assertEquals(12, ContractorPortalTokens.SESSION_TTL_HOURS);
        assertNotNull(resp.sessionToken());
        assertEquals("Asha Consultant", resp.contractorName());
        assertTrue(!resp.expiresAt().isBefore(before.plusHours(12)));
        assertTrue(!resp.expiresAt().isAfter(after.plusHours(12)));

        ArgumentCaptor<PayrollContractorSession> captor = ArgumentCaptor.forClass(PayrollContractorSession.class);
        verify(sessionRepository, times(1)).save(captor.capture());
        PayrollContractorSession saved = captor.getValue();
        assertEquals(TENANT, saved.getTenantId());
        assertEquals("c-1", saved.getContractorId());
        // Only the SHA-256 digest is persisted — never the raw session token.
        assertEquals(ContractorPortalTokens.hash(resp.sessionToken()), saved.getTokenHash());
        assertEquals(64, saved.getTokenHash().length());
        assertNotEquals(resp.sessionToken(), saved.getTokenHash());
        assertEquals(resp.expiresAt(), saved.getExpiresAt());
        assertNull(saved.getRevokedAt());
        assertNull(saved.getLastUsedAt());
        assertNotNull(saved.getCreatedAt());

        // The portal token itself is untouched by the exchange (no burn/rotate).
        assertEquals(ContractorPortalTokens.hash(raw), active.getPortalTokenHash());
    }

    @Test
    void exchangeExpiredAndWrongTokenShareTheGeneric403AndCreateNothing() {
        String raw = "expired-portal-token-0123456789abcdef";
        PayrollContractor active = contractor(TENANT, "c-1", raw, OffsetDateTime.now().minusDays(1));
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(active));
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash("wrong-token")))
                .thenReturn(Optional.empty());

        BusinessException expired = assertThrows(BusinessException.class,
                () -> service.exchangePortalSession(raw));
        BusinessException wrong = assertThrows(BusinessException.class,
                () -> service.exchangePortalSession("wrong-token"));
        assertEquals(403, expired.status());
        assertEquals(403, wrong.status());
        assertEquals(TOKEN_MESSAGE, expired.getMessage());
        assertEquals(wrong.getMessage(), expired.getMessage());
        verify(sessionRepository, never()).save(any(PayrollContractorSession.class));
    }

    @Test
    void exchangeBlankOrMissingTokenIsTheGeneric403() {
        assertEquals(403, assertThrows(BusinessException.class,
                () -> service.exchangePortalSession(null)).status());
        assertEquals(403, assertThrows(BusinessException.class,
                () -> service.exchangePortalSession("  ")).status());
        verify(sessionRepository, never()).save(any(PayrollContractorSession.class));
    }

    @Test
    void portalTokenViewStillWorksAfterASessionIsCreated() {
        // Rotation interplay, direction 1: session creation must not burn
        // or rotate the long-lived portal token — the token self-view
        // (listOwnPayslipsByPortalToken) keeps answering afterwards.
        String raw = "valid-portal-token-0123456789abcdef";
        PayrollContractor active = contractor(TENANT, "c-1", raw, OffsetDateTime.now().plusDays(30));
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(active));
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "c-1"))
                .thenReturn(List.of(payslip("p-1", TENANT, "c-1")));

        service.exchangePortalSession(raw);

        assertEquals(1, service.listOwnPayslipsByPortalToken(raw, null, null).size());
    }

    // --- session view ---

    @Test
    void sessionViewListsOwnPayslipsAndTouchesLastUsedAt() {
        String raw = "live-session-token-0123456789abcdef";
        PayrollContractorSession live = session(TENANT, "c-1", raw,
                OffsetDateTime.now().plusHours(6), null);
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(live));
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "c-1"))
                .thenReturn(List.of(payslip("p-1", TENANT, "c-1")));

        OffsetDateTime expiryBeforeTouch = live.getExpiresAt();
        OffsetDateTime before = OffsetDateTime.now();
        List<ContractorPayslipResponse> rows = service.listOwnPayslipsByPortalSession(raw, null, null);

        assertEquals(1, rows.size());
        assertEquals("c-1", rows.get(0).contractorId());
        assertNotNull(live.getLastUsedAt());
        assertTrue(!live.getLastUsedAt().isBefore(before));
        verify(sessionRepository, times(1)).save(live);
        // Touch never extends the fixed expiry.
        assertEquals(expiryBeforeTouch, live.getExpiresAt());
    }

    @Test
    void sessionViewPeriodFilterPassesThroughLikeTheTokenView() {
        String raw = "live-session-token-0123456789abcdef";
        PayrollContractorSession live = session(TENANT, "c-1", raw,
                OffsetDateTime.now().plusHours(6), null);
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(live));
        when(payslipRepository
                .findByTenantIdAndContractorIdAndPeriodYearAndPeriodMonthOrderByPeriodYearDescPeriodMonthDesc(
                        TENANT, "c-1", 2026, 11))
                .thenReturn(List.of(payslip("p-1", TENANT, "c-1")));

        assertEquals(1, service.listOwnPayslipsByPortalSession(raw, 2026, 11).size());

        BusinessException badFilter = assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalSession(raw, null, 11));
        assertEquals(400, badFilter.status());
    }

    @Test
    void sessionViewUnknownExpiredRevokedAndBlankShareOneGeneric403() {
        String unknownRaw = "unknown-session-token-0123456789abc";
        String expiredRaw = "expired-session-token-0123456789ab";
        String revokedRaw = "revoked-session-token-0123456789ab";
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(unknownRaw)))
                .thenReturn(Optional.empty());
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(expiredRaw)))
                .thenReturn(Optional.of(session(TENANT, "c-1", expiredRaw,
                        OffsetDateTime.now().minusMinutes(1), null)));
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(revokedRaw)))
                .thenReturn(Optional.of(session(TENANT, "c-1", revokedRaw,
                        OffsetDateTime.now().plusHours(6), OffsetDateTime.now().minusMinutes(5))));

        String message = null;
        for (String raw : List.of(unknownRaw, expiredRaw, revokedRaw)) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> service.listOwnPayslipsByPortalSession(raw, null, null));
            assertEquals(403, ex.status());
            if (message == null) {
                message = ex.getMessage();
            }
            assertEquals(message, ex.getMessage());
        }
        assertEquals(SESSION_MESSAGE, message);
        assertEquals(403, assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalSession(null, null, null)).status());
        assertEquals(403, assertThrows(BusinessException.class,
                () -> service.listOwnPayslipsByPortalSession(" ", null, null)).status());
        // No payslip read ever happens for a dead session.
        verifyNoInteractions(payslipRepository);
    }

    @Test
    void touchFailureDoesNotFailTheSessionRead() {
        String raw = "live-session-token-0123456789abcdef";
        PayrollContractorSession live = session(TENANT, "c-1", raw,
                OffsetDateTime.now().plusHours(6), null);
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(live));
        when(sessionRepository.save(any(PayrollContractorSession.class)))
                .thenThrow(new RuntimeException("touch store unavailable"));
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "c-1"))
                .thenReturn(List.of(payslip("p-1", TENANT, "c-1")));

        // Best-effort touch: the read is served even when the touch write fails.
        assertEquals(1, service.listOwnPayslipsByPortalSession(raw, null, null).size());
    }

    @Test
    void crossTenantSessionReadsOnlyTheSessionTenantsPayslips() {
        // The session row is tenant-2's; the read must be scoped by THAT
        // tenant (taken from the row), never by any caller-supplied value.
        String raw = "foreign-session-token-0123456789a";
        PayrollContractorSession foreign = session("tenant-2", "c-9", raw,
                OffsetDateTime.now().plusHours(6), null);
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(foreign));
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                "tenant-2", "c-9"))
                .thenReturn(List.of(payslip("p-9", "tenant-2", "c-9")));

        List<ContractorPayslipResponse> rows = service.listOwnPayslipsByPortalSession(raw, null, null);

        assertEquals(1, rows.size());
        assertEquals("c-9", rows.get(0).contractorId());
        verify(payslipRepository, times(1))
                .findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc("tenant-2", "c-9");
        verify(payslipRepository, never())
                .findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(TENANT, "c-9");
    }

    // --- logout ---

    @Test
    void logoutRevokesAKnownSessionAndRepeatLogoutIsIdempotent() {
        String raw = "live-session-token-0123456789abcdef";
        PayrollContractorSession live = session(TENANT, "c-1", raw,
                OffsetDateTime.now().plusHours(6), null);
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(live));

        ContractorSessionLogoutResponse first = service.logoutPortalSession(raw);
        assertTrue(first.ok());
        assertNotNull(live.getRevokedAt());
        OffsetDateTime revokedAt = live.getRevokedAt();

        ContractorSessionLogoutResponse second = service.logoutPortalSession(raw);
        assertTrue(second.ok());
        // Idempotent: the original revocation instant stands, no second write.
        assertEquals(revokedAt, live.getRevokedAt());
        verify(sessionRepository, times(1)).save(live);
    }

    @Test
    void logoutOfExpiredKnownSessionStillSucceedsAndRevokes() {
        String raw = "expired-session-token-0123456789ab";
        PayrollContractorSession expired = session(TENANT, "c-1", raw,
                OffsetDateTime.now().minusMinutes(1), null);
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(expired));

        assertTrue(service.logoutPortalSession(raw).ok());
        assertNotNull(expired.getRevokedAt());
    }

    @Test
    void logoutUnknownOrBlankTokenIsTheGeneric403() {
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash("nope")))
                .thenReturn(Optional.empty());

        BusinessException unknown = assertThrows(BusinessException.class,
                () -> service.logoutPortalSession("nope"));
        assertEquals(403, unknown.status());
        assertEquals(SESSION_MESSAGE, unknown.getMessage());
        assertEquals(403, assertThrows(BusinessException.class,
                () -> service.logoutPortalSession(null)).status());
        assertEquals(403, assertThrows(BusinessException.class,
                () -> service.logoutPortalSession(" ")).status());
        verify(sessionRepository, never()).save(any(PayrollContractorSession.class));
    }

    // --- rotation interplay (direction 2) ---

    @Test
    void mintRotationRevokesOutstandingSessionsForTheContractor() {
        PayrollContractor active = contractor(TENANT, "c-1", "old-token", null);
        when(contractorRepository.findByTenantIdAndId(TENANT, "c-1")).thenReturn(Optional.of(active));
        when(sessionRepository.revokeAllLiveForContractor(anyString(), anyString(), any(OffsetDateTime.class)))
                .thenReturn(2);

        ContractorPortalTokenResponse minted = service.mintPortalTokenForActor(TENANT, ACTOR, "c-1");

        assertNotNull(minted.portalToken());
        assertEquals(ContractorPortalTokens.hash(minted.portalToken()), active.getPortalTokenHash());
        ArgumentCaptor<OffsetDateTime> revokedCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(sessionRepository, times(1))
                .revokeAllLiveForContractor(org.mockito.ArgumentMatchers.eq(TENANT),
                        org.mockito.ArgumentMatchers.eq("c-1"), revokedCaptor.capture());
        assertNotNull(revokedCaptor.getValue());
    }

    // --- legacy wiring ---

    @Test
    void legacyConstructorWithoutSessionRepositoryRefusesSessionPathsWith501() {
        ContractorServiceImpl legacy = new ContractorServiceImpl(
                contractorRepository, payslipRepository, runRepository);
        String raw = "valid-portal-token-0123456789abcdef";
        PayrollContractor active = contractor(TENANT, "c-1", raw, OffsetDateTime.now().plusDays(30));
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash(raw)))
                .thenReturn(Optional.of(active));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> legacy.exchangePortalSession(raw));
        assertEquals(501, ex.status());
    }
}
