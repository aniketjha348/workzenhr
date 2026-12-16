package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.EmployeeTaxProfile;
import com.workzenhr.modules.payroll.domain.InvestmentProof;
import com.workzenhr.modules.payroll.infrastructure.EmployeeTaxProfileRepository;
import com.workzenhr.modules.payroll.infrastructure.InvestmentProofRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Tax-profile self-service binding tests (audit C-2): the employee for
 * upsert / declaration-submit / proof-create must come ONLY from the
 * session employeeId parameter. A client-supplied body {@code employeeId}
 * naming another employee must be ignored (silently — FE clients send it),
 * never honoured and never used as a fallback when the session employee
 * is blank. Repositories are mocked with the module's usual style.
 */
class TaxProfileServiceImplTest {

    private static final String TENANT = "tenant-a";
    private static final String SELF = "emp-self";
    private static final String VICTIM = "emp-victim";
    private static final String FY = "2026-27";
    private static final String SELF_EMAIL = "self@acme.test";

    private final EmployeeTaxProfileRepository profileRepository =
            mock(EmployeeTaxProfileRepository.class);
    private final InvestmentProofRepository proofRepository =
            mock(InvestmentProofRepository.class);
    private final TaxProfileServiceImpl service =
            new TaxProfileServiceImpl(profileRepository, proofRepository);

    @BeforeEach
    void stubSaves() {
        when(profileRepository.save(any(EmployeeTaxProfile.class))).thenAnswer(inv -> {
            EmployeeTaxProfile profile = inv.getArgument(0);
            if (profile.getId() == null) {
                profile.setId("profile-1");
            }
            return profile;
        });
        when(proofRepository.save(any(InvestmentProof.class))).thenAnswer(inv -> {
            InvestmentProof proof = inv.getArgument(0);
            if (proof.getId() == null) {
                proof.setId("proof-1");
            }
            return proof;
        });
    }

    private static EmployeeTaxProfile profile(String id, String employeeId, String status) {
        EmployeeTaxProfile profile = new EmployeeTaxProfile();
        profile.setId(id);
        profile.setTenantId(TENANT);
        profile.setEmployeeId(employeeId);
        profile.setFinancialYear(FY);
        profile.setRegime("NEW");
        profile.setDeclarationStatus(status);
        return profile;
    }

    @Test
    void upsertBindsSessionEmployeeAndIgnoresBodyEmployeeId() {
        when(profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, SELF, FY))
                .thenReturn(Optional.empty());
        when(profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, VICTIM, FY))
                .thenReturn(Optional.empty());

        // Body names the victim; the session employee is SELF.
        TaxProfileResponse response = service.upsertTaxProfileForActor(TENANT, SELF, SELF_EMAIL,
                new TaxProfileUpsertRequest(VICTIM, FY, "OLD", null, null, null, null, null, null, null));

        assertThat(response.employeeId()).isEqualTo(SELF);
        ArgumentCaptor<EmployeeTaxProfile> captor =
                ArgumentCaptor.forClass(EmployeeTaxProfile.class);
        verify(profileRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().getEmployeeId()).isEqualTo(SELF);
        verify(profileRepository, never())
                .findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, VICTIM, FY);
    }

    @Test
    void submitBindsSessionEmployeeAndIgnoresBodyEmployeeId() {
        EmployeeTaxProfile selfProfile = profile("profile-self", SELF, "DRAFT");
        EmployeeTaxProfile victimProfile = profile("profile-victim", VICTIM, "DRAFT");
        when(profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, SELF, FY))
                .thenReturn(Optional.of(selfProfile));
        when(profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, VICTIM, FY))
                .thenReturn(Optional.of(victimProfile));

        TaxProfileResponse response = service.submitDeclaration(TENANT, SELF, SELF_EMAIL,
                new DeclarationSubmitRequest(VICTIM, FY));

        assertThat(response.employeeId()).isEqualTo(SELF);
        assertThat(response.declarationStatus()).isEqualTo("SUBMITTED");
        assertThat(selfProfile.getDeclarationStatus()).isEqualTo("SUBMITTED");
        assertThat(selfProfile.getSubmittedByEmail()).isEqualTo(SELF_EMAIL);
        // The victim's declaration must be untouched.
        assertThat(victimProfile.getDeclarationStatus()).isEqualTo("DRAFT");
        ArgumentCaptor<EmployeeTaxProfile> captor =
                ArgumentCaptor.forClass(EmployeeTaxProfile.class);
        verify(profileRepository).save(captor.capture());
        assertThat(captor.getValue()).isSameAs(selfProfile);
        verify(profileRepository, never())
                .findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, VICTIM, FY);
    }

    @Test
    void createInvestmentProofBindsSessionEmployeeAndIgnoresBodyEmployeeId() {
        when(profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, SELF, FY))
                .thenReturn(Optional.of(profile("profile-self", SELF, "DRAFT")));
        when(profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, VICTIM, FY))
                .thenReturn(Optional.of(profile("profile-victim", VICTIM, "DRAFT")));

        InvestmentProofResponse response = service.createInvestmentProofForActor(TENANT, SELF,
                SELF_EMAIL,
                new InvestmentProofCreateRequest(VICTIM, FY, "80C", "LIC premium",
                        new BigDecimal("12000"), "doc-1"));

        assertThat(response.employeeId()).isEqualTo(SELF);
        assertThat(response.taxProfileId()).isEqualTo("profile-self");
        ArgumentCaptor<InvestmentProof> captor = ArgumentCaptor.forClass(InvestmentProof.class);
        verify(proofRepository).save(captor.capture());
        assertThat(captor.getValue().getEmployeeId()).isEqualTo(SELF);
        assertThat(captor.getValue().getTaxProfileId()).isEqualTo("profile-self");
        verify(profileRepository, never())
                .findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, VICTIM, FY);
    }

    @Test
    void blankSessionEmployeeRejectsSelfServiceWritesDespiteBodyEmployeeId() {
        // Body names the victim and the victim's profile exists, so honouring
        // the body would silently succeed — the fix must reject instead.
        when(profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(TENANT, VICTIM, FY))
                .thenReturn(Optional.of(profile("profile-victim", VICTIM, "DRAFT")));

        assertThatThrownBy(() -> service.upsertTaxProfileForActor(TENANT, " ", SELF_EMAIL,
                new TaxProfileUpsertRequest(VICTIM, FY, "OLD", null, null, null, null, null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("Employee is required.");
                });
        assertThatThrownBy(() -> service.submitDeclaration(TENANT, null, SELF_EMAIL,
                new DeclarationSubmitRequest(VICTIM, FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("Employee is required.");
                });
        assertThatThrownBy(() -> service.createInvestmentProofForActor(TENANT, null, SELF_EMAIL,
                new InvestmentProofCreateRequest(VICTIM, FY, "80C", "LIC premium",
                        new BigDecimal("12000"), "doc-1")))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("Employee is required.");
                });
        verify(profileRepository, never()).save(any(EmployeeTaxProfile.class));
        verify(proofRepository, never()).save(any(InvestmentProof.class));
    }
}
