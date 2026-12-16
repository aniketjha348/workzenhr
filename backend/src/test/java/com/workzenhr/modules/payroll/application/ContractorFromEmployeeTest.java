package com.workzenhr.modules.payroll.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollContractor;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorPayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorSessionRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.platform.tenant.ContractorSourcePort;
import com.workzenhr.platform.tenant.ContractorSourcePort.ContractorSourceFacts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * From-employee contractor create (Wave U3/V32): full fact mapping
 * (sensitive values persisted, response carries only bank last-4),
 * CON-&lt;n&gt; auto-sequence when no code is supplied, explicit-code
 * collisions, the one-live-contractor-per-source-employee 409 guard
 * (ENDED predecessors allowed), unknown/foreign employee 404 and the
 * commercial-term validations shared with direct create.
 */
class ContractorFromEmployeeTest {

    private static final String TENANT = "tenant-1";
    private static final String ACTOR = "payroll-admin@example.com";
    private static final String EMPLOYEE = "emp-1";

    private final PayrollContractorRepository contractorRepository = mock(PayrollContractorRepository.class);
    private final PayrollContractorPayslipRepository payslipRepository = mock(PayrollContractorPayslipRepository.class);
    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final PayrollContractorSessionRepository sessionRepository = mock(PayrollContractorSessionRepository.class);
    private final ContractorSourcePort sourcePort = mock(ContractorSourcePort.class);

    private ContractorServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ContractorServiceImpl(
                contractorRepository, payslipRepository, runRepository, sessionRepository, sourcePort);
        when(contractorRepository.save(any(PayrollContractor.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private static ContractorSourceFacts facts(String joiningDate) {
        return new ContractorSourceFacts(
                "Asha Rao", "asha@example.com", "9812345678", "ABCDE1234F",
                "100200300400", "ESI-7788", "123456789012", "SBIN0123456",
                "State Bank of India", "dept-ops", "des-consultant", "emp-manager",
                "CONTRACT", joiningDate);
    }

    private static ContractorFromEmployeeRequest request(String code, LocalDate start) {
        return new ContractorFromEmployeeRequest(
                code, new BigDecimal("80000"), "TECHNICAL_194J", null,
                start, LocalDate.of(2027, 3, 31), Boolean.TRUE, null);
    }

    private void stubLiveEmployee(String joiningDate) {
        when(sourcePort.fetch(TENANT, EMPLOYEE)).thenReturn(Optional.of(facts(joiningDate)));
        when(contractorRepository.existsByTenantIdAndSourceEmployeeIdAndStatusNot(
                TENANT, EMPLOYEE, "ENDED")).thenReturn(false);
    }

    @Test
    void copiesEmployeeFactsAutoSequencesCodeAndDefaultsFromJoiningDate() {
        stubLiveEmployee("2026-01-15");
        when(contractorRepository.findAllContractorCodesByTenantId(TENANT))
                .thenReturn(List.of("CON-0003", "C-9", "CON-0001"));
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "CON-0004")).thenReturn(false);

        ContractorResponse response = service.createContractorFromEmployeeForActor(
                TENANT, ACTOR, EMPLOYEE, request(null, null));

        assertEquals("CON-0004", response.contractorCode());
        assertEquals("Asha Rao", response.name());
        assertEquals("asha@example.com", response.email());
        assertEquals("asha@example.com", response.portalEmail());
        assertEquals("9812345678", response.phone());
        assertEquals("ABCDE1234F", response.pan());
        assertEquals("9012", response.bankAccountLast4());
        assertEquals("SBIN0123456", response.bankIfsc());
        assertEquals("State Bank of India", response.bankName());
        assertEquals("dept-ops", response.departmentId());
        assertEquals("des-consultant", response.designationId());
        assertEquals("emp-manager", response.managerEmployeeId());
        assertEquals("TECHNICAL_194J", response.tdsSection());
        assertEquals("BANK_TRANSFER", response.paymentMethod());
        assertEquals(Boolean.TRUE, response.epfEnabled());
        assertEquals(Boolean.FALSE, response.esiEnabled());
        // No explicit contractStart -> the employee joining date is the default.
        assertEquals(LocalDate.of(2026, 1, 15), response.contractStart());
        assertEquals(LocalDate.of(2027, 3, 31), response.contractEnd());
        assertEquals("ACTIVE", response.status());
        assertEquals(EMPLOYEE, response.sourceEmployeeId());
        assertEquals(TENANT, response.tenantId());

        // Persisted row carries the FULL sensitive values (disbursement copy),
        // while ContractorResponse above exposes only the derived last-4.
        ArgumentCaptor<PayrollContractor> captor = ArgumentCaptor.forClass(PayrollContractor.class);
        verify(contractorRepository).save(captor.capture());
        PayrollContractor saved = captor.getValue();
        assertEquals("123456789012", saved.getBankAccountNumber());
        assertEquals("9012", saved.getBankAccountLast4());
        assertEquals("100200300400", saved.getUan());
        assertEquals("ESI-7788", saved.getEsiNumber());
        assertEquals(EMPLOYEE, saved.getSourceEmployeeId());
        verify(sourcePort).fetch(TENANT, EMPLOYEE);
    }

    @Test
    void explicitCodeAndExplicitContractStartWinOverAutoDefaults() {
        stubLiveEmployee("2026-01-15");
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "C-CUSTOM")).thenReturn(false);

        ContractorResponse response = service.createContractorFromEmployeeForActor(
                TENANT, ACTOR, EMPLOYEE, request("C-CUSTOM", LocalDate.of(2026, 4, 1)));

        assertEquals("C-CUSTOM", response.contractorCode());
        assertEquals(LocalDate.of(2026, 4, 1), response.contractStart());
    }

    @Test
    void autoSequenceSkipsCodesAlreadyTaken() {
        stubLiveEmployee("2026-01-15");
        when(contractorRepository.findAllContractorCodesByTenantId(TENANT))
                .thenReturn(List.of("CON-0003"));
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "CON-0004")).thenReturn(true);
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "CON-0005")).thenReturn(false);

        ContractorResponse response = service.createContractorFromEmployeeForActor(
                TENANT, ACTOR, EMPLOYEE, request(null, null));

        assertEquals("CON-0005", response.contractorCode());
    }

    @Test
    void explicitDuplicateCodeConflictsWithinTenant() {
        stubLiveEmployee("2026-01-15");
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "C-DUP")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(
                        TENANT, ACTOR, EMPLOYEE, request("C-DUP", null)));
        assertEquals(409, ex.status());
        verify(contractorRepository, never()).save(any(PayrollContractor.class));
    }

    @Test
    void duplicateLiveContractorForSameSourceEmployeeConflicts() {
        when(sourcePort.fetch(TENANT, EMPLOYEE)).thenReturn(Optional.of(facts("2026-01-15")));
        when(contractorRepository.existsByTenantIdAndSourceEmployeeIdAndStatusNot(
                TENANT, EMPLOYEE, "ENDED")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(
                        TENANT, ACTOR, EMPLOYEE, request(null, null)));
        assertEquals(409, ex.status());
        verify(contractorRepository, never()).save(any(PayrollContractor.class));
    }

    @Test
    void endedPredecessorForSameEmployeeAllowsAFreshEngagement() {
        // The guard probes status != ENDED, so a source employee whose only
        // prior contractor is ENDED (probe false) can be engaged again.
        stubLiveEmployee("2026-01-15");
        when(contractorRepository.findAllContractorCodesByTenantId(TENANT)).thenReturn(List.of());
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "CON-0001")).thenReturn(false);

        ContractorResponse response = service.createContractorFromEmployeeForActor(
                TENANT, ACTOR, EMPLOYEE, request(null, null));

        assertEquals("CON-0001", response.contractorCode());
        assertEquals("ACTIVE", response.status());
        assertEquals(EMPLOYEE, response.sourceEmployeeId());
        verify(contractorRepository).existsByTenantIdAndSourceEmployeeIdAndStatusNot(
                TENANT, EMPLOYEE, "ENDED");
    }

    @Test
    void unknownEmployeeIs404AndSavesNothing() {
        when(sourcePort.fetch(TENANT, EMPLOYEE)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(
                        TENANT, ACTOR, EMPLOYEE, request(null, null)));
        assertEquals(404, ex.status());
        assertEquals("Employee not found.", ex.getMessage());
        verify(contractorRepository, never()).save(any(PayrollContractor.class));
    }

    @Test
    void invalidCommercialTermsAre400BeforeAnyCopy() {
        // Missing / negative pay rate.
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(TENANT, ACTOR, EMPLOYEE,
                        new ContractorFromEmployeeRequest(null, null, "NONE", null, null, null, null, null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(TENANT, ACTOR, EMPLOYEE,
                        new ContractorFromEmployeeRequest(null, new BigDecimal("-1"), "NONE", null, null, null, null, null))).status());
        // Unknown TDS section / payment method.
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(TENANT, ACTOR, EMPLOYEE,
                        new ContractorFromEmployeeRequest(null, new BigDecimal("1"), "WHATEVER", null, null, null, null, null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(TENANT, ACTOR, EMPLOYEE,
                        new ContractorFromEmployeeRequest(null, new BigDecimal("1"), "NONE", "BARTER", null, null, null, null))).status());
        // Blank employee id / missing payload.
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(TENANT, ACTOR, " ", request(null, null))).status());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(TENANT, ACTOR, EMPLOYEE, null)).status());
        verify(contractorRepository, never()).save(any(PayrollContractor.class));
    }

    @Test
    void invertedContractWindowIs400() {
        stubLiveEmployee("2026-01-15");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(TENANT, ACTOR, EMPLOYEE,
                        new ContractorFromEmployeeRequest(null, new BigDecimal("80000"), "NONE", null,
                                LocalDate.of(2027, 1, 1), LocalDate.of(2026, 1, 1), null, null)));
        assertEquals(400, ex.status());
        verify(contractorRepository, never()).save(any(PayrollContractor.class));
    }

    @Test
    void unparseableJoiningDateStaysOpenEndedInsteadOfFailingTheCopy() {
        stubLiveEmployee("not-a-date");
        when(contractorRepository.findAllContractorCodesByTenantId(TENANT)).thenReturn(List.of());
        when(contractorRepository.existsByTenantIdAndContractorCode(TENANT, "CON-0001")).thenReturn(false);

        ContractorResponse response = service.createContractorFromEmployeeForActor(
                TENANT, ACTOR, EMPLOYEE,
                new ContractorFromEmployeeRequest(null, new BigDecimal("80000"), "NONE", null, null, null, null, null));

        assertNull(response.contractStart());
        assertEquals("ACTIVE", response.status());
    }

    @Test
    void blankSourceNameIs400() {
        ContractorSourceFacts nameless = new ContractorSourceFacts(
                null, "x@example.com", null, null, null, null, null, null, null,
                null, null, null, null, "2026-01-15");
        when(sourcePort.fetch(TENANT, EMPLOYEE)).thenReturn(Optional.of(nameless));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createContractorFromEmployeeForActor(
                        TENANT, ACTOR, EMPLOYEE, request(null, null)));
        assertEquals(400, ex.status());
        verify(contractorRepository, never()).save(any(PayrollContractor.class));
    }

    @Test
    void legacyConstructorWithoutSourcePortRefuses501() {
        ContractorServiceImpl legacy = new ContractorServiceImpl(
                contractorRepository, payslipRepository, runRepository);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> legacy.createContractorFromEmployeeForActor(
                        TENANT, ACTOR, EMPLOYEE, request(null, null)));
        assertEquals(501, ex.status());
        verify(contractorRepository, never()).save(any(PayrollContractor.class));
    }
}
