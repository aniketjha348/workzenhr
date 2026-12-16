package com.workzenhr.modules.payroll.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.infrastructure.TenantRlsBinder;
import com.workzenhr.modules.payroll.domain.PayrollContractor;
import com.workzenhr.modules.payroll.domain.PayrollContractorSession;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorPayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorSessionRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.platform.tenant.ContractorSourcePort;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Public contractor portal requests start in platform scope (no session/host
 * context) and must switch to the resolved contractor's tenant RLS scope
 * before reading payslips or writing sessions.
 */
class ContractorPortalRlsBindingTest {

    private static final String TENANT = "tenant-a";

    private final PayrollContractorRepository contractorRepository = mock(PayrollContractorRepository.class);
    private final PayrollContractorPayslipRepository payslipRepository = mock(PayrollContractorPayslipRepository.class);
    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final PayrollContractorSessionRepository sessionRepository =
            mock(PayrollContractorSessionRepository.class);
    private final PasswordHasher passwordHasher = mock(PasswordHasher.class);
    private final TenantRlsBinder rlsBinder = mock(TenantRlsBinder.class);

    private ContractorServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ObjectProvider<TenantRlsBinder> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(rlsBinder);
        service = new ContractorServiceImpl(
                contractorRepository, payslipRepository, runRepository, sessionRepository,
                mock(ContractorSourcePort.class), passwordHasher, provider);
        when(contractorRepository.save(any(PayrollContractor.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(sessionRepository.save(any(PayrollContractorSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private PayrollContractor contractor(String rawToken) {
        PayrollContractor contractor = new PayrollContractor();
        contractor.setId("contractor-1");
        contractor.setTenantId(TENANT);
        contractor.setName("Contractor");
        contractor.setPayRateMonthly(new BigDecimal("100000"));
        contractor.setTdsSection("NONE");
        contractor.setStatus("ACTIVE");
        contractor.setPortalTokenHash(ContractorPortalTokens.hash(rawToken));
        contractor.setPortalTokenExpiresAt(OffsetDateTime.now().plusDays(10));
        return contractor;
    }

    @Test
    void tokenViewBindsTheContractorsTenantBeforeReadingPayslips() {
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash("raw-token")))
                .thenReturn(Optional.of(contractor("raw-token")));
        when(payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "contractor-1")).thenReturn(List.of());

        service.listOwnPayslipsByPortalToken("raw-token", null, null);

        verify(rlsBinder).bindCurrentTransaction(TENANT);
        verify(payslipRepository).findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "contractor-1");
    }

    @Test
    void sessionViewBindsTheSessionTenantBeforeReadingPayslips() {
        PayrollContractorSession session = new PayrollContractorSession();
        session.setId("session-1");
        session.setTenantId(TENANT);
        session.setContractorId("contractor-1");
        session.setTokenHash(ContractorPortalTokens.hash("raw-session"));
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));
        when(sessionRepository.findByTokenHash(ContractorPortalTokens.hash("raw-session")))
                .thenReturn(Optional.of(session));

        service.listOwnPayslipsByPortalSession("raw-session", 2026, 6);

        verify(rlsBinder).bindCurrentTransaction(TENANT);
        verify(payslipRepository)
                .findByTenantIdAndContractorIdAndPeriodYearAndPeriodMonthOrderByPeriodYearDescPeriodMonthDesc(
                        TENANT, "contractor-1", 2026, 6);
    }

    @Test
    void sessionExchangeBindsTheTenantBeforeInsertingTheSession() {
        when(contractorRepository.findByPortalTokenHash(ContractorPortalTokens.hash("raw-token")))
                .thenReturn(Optional.of(contractor("raw-token")));

        ContractorSessionExchangeResponse response = service.exchangePortalSession("raw-token");

        verify(rlsBinder).bindCurrentTransaction(TENANT);
        verify(sessionRepository).save(any(PayrollContractorSession.class));
        assertEquals("Contractor", response.contractorName());
    }

    @Test
    void passwordExchangeBindsTheTenantBeforeMintingTheSession() {
        PayrollContractor contractor = contractor("unused");
        contractor.setContractorCode("CON-0001");
        contractor.setPortalPasswordHash("stored");
        when(contractorRepository.findByTenantIdAndContractorCode(TENANT, "CON-0001"))
                .thenReturn(Optional.of(contractor));
        when(passwordHasher.matches("secret123", "stored")).thenReturn(true);

        service.exchangePortalSessionByPassword(TENANT, "CON-0001", "secret123");

        verify(rlsBinder).bindCurrentTransaction(TENANT);
        verify(sessionRepository).save(any(PayrollContractorSession.class));
    }
}
