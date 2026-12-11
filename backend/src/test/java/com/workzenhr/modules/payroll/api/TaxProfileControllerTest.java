package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.InvestmentProofResponse;
import com.workzenhr.modules.payroll.application.TaxProfileListResponse;
import com.workzenhr.modules.payroll.application.TaxProfileResponse;
import com.workzenhr.modules.payroll.application.TaxProfileService;
import com.workzenhr.modules.payroll.application.TaxProfileUpsertRequest;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tax-profile controller shell tests (audit C-2, extended by H-3): the proof
 * list honours a client-supplied {@code employeeId}/{@code employeeIdFilter}
 * only when the caller holds {@code payroll:process} or
 * {@code payroll:read_all} (or {@code "*"}); otherwise the effective
 * employee is the session employee, and an unlinked non-privileged caller
 * gets the {@code requireEmployeeId()} error. The
 * upsert follows the same privileged-target rule for its body
 * {@code employeeId} (HR edit dialog), while submit/proof-create stay
 * session-only. Service semantics are pinned in {@code TaxProfileServiceImplTest}.
 */
class TaxProfileControllerTest {

    private static final String TENANT = "tenant-a";
    private static final String SELF = "emp-self";
    private static final String VICTIM = "emp-victim";
    private static final String FY = "2026-27";

    private final TaxProfileService service = mock(TaxProfileService.class);
    private final CurrentUserProvider provider = mock(CurrentUserProvider.class);

    private static final InvestmentProofResponse SAMPLE = new InvestmentProofResponse(
            "proof-1", VICTIM, "profile-victim", FY, "80C", "LIC premium",
            new BigDecimal("12000"), "doc-1", "SUBMITTED", "victim@acme.test",
            null, null, null, null, null);

    private static final TaxProfileResponse SAMPLE_PROFILE = new TaxProfileResponse(
            "profile-1", VICTIM, FY, "OLD", null, null, null, null, null, null,
            null, "DRAFT", null, null, null, null, null, null, null, null, null, null);

    private static final String EMAIL = "self@acme.test";

    private static TaxProfileUpsertRequest upsertRequest(String bodyEmployeeId) {
        return new TaxProfileUpsertRequest(bodyEmployeeId, FY, "OLD",
                null, null, null, null, null, null, null);
    }

    private static CurrentUser actor(String employeeId, List<String> permissions) {
        return new CurrentUser("user-1", TENANT, "self@acme.test", "Self", "EMPLOYEE",
                "ACTIVE", employeeId, false, permissions, SessionScope.TENANT);
    }

    private TaxProfileController controllerFor(CurrentUser actor) {
        when(provider.requireTenantUser()).thenReturn(actor);
        return new TaxProfileController(service, provider);
    }

    @Test
    void nonPrivilegedProofListIgnoresEmployeeFilterAndUsesSessionEmployee() {
        TaxProfileController controller =
                controllerFor(actor(SELF, List.of("ess:access")));
        when(service.listInvestmentProofsForActorScoped(TENANT, SELF, FY))
                .thenReturn(List.of(SAMPLE));

        var result = controller.listInvestmentProofs(FY, VICTIM, null);

        assertThat(result.data().get("rows")).isEqualTo(List.of(SAMPLE));
        verify(service).listInvestmentProofsForActorScoped(TENANT, SELF, FY);
        verify(service, never()).listInvestmentProofsForActorScoped(eq(TENANT), eq(VICTIM), any());
    }

    /** Mirrors CurrentUserProviderImpl.requireEmployeeId() for an unlinked login. */
    private void stubUnlinkedRequireEmployeeId() {
        when(provider.requireEmployeeId()).thenThrow(new BusinessException(
                ErrorCodes.VALIDATION_FAILED, 400,
                "Your account is not linked to an employee profile."));
    }

    @Test
    void nonPrivilegedProofListWithBlankSessionEmployeeErrorsAndNeverCallsService() {
        // Task-5 (audit H-3) linkage case, replacing the Task-3 fixture
        // that encoded blank⇒tenant-wide: an unlinked caller without
        // payroll:process/payroll:read_all now gets the standard
        // requireEmployeeId() error and the service is never called with
        // a blank (workspace) scope.
        TaxProfileController controller =
                controllerFor(actor(null, List.of("ess:access")));
        stubUnlinkedRequireEmployeeId();

        assertThatThrownBy(() -> controller.listInvestmentProofs(FY, VICTIM, VICTIM))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("not linked to an employee profile");
                });
        verifyNoInteractions(service);
    }

    @Test
    void privilegedProofListHonoursEmployeeFilter() {
        TaxProfileController controller =
                controllerFor(actor("emp-hr", List.of("payroll:process")));
        when(service.listInvestmentProofsForActorScoped(TENANT, VICTIM, FY))
                .thenReturn(List.of(SAMPLE));

        assertThat(controller.listInvestmentProofs(FY, VICTIM, null).data().get("rows"))
                .isEqualTo(List.of(SAMPLE));
        assertThat(controller.listInvestmentProofs(FY, null, VICTIM).data().get("rows"))
                .isEqualTo(List.of(SAMPLE));

        verify(service, times(2)).listInvestmentProofsForActorScoped(TENANT, VICTIM, FY);
    }

    // ------------------------------------------------------------------
    // Upsert (PUT /tax-profiles): privileged-target rule (fix round 1).
    // The controller passes the EFFECTIVE employee as the service's
    // employeeId parameter; the service itself stays session-param-only.
    // ------------------------------------------------------------------

    @Test
    void privilegedUpsertHonoursBodyEmployeeId() {
        TaxProfileController controller =
                controllerFor(actor("emp-hr", List.of("payroll:process")));
        when(service.upsertTaxProfileForActor(any(), any(), any(), any()))
                .thenReturn(SAMPLE_PROFILE);
        var request = upsertRequest(VICTIM);

        assertThat(controller.upsertTaxProfile(request).data()).isEqualTo(SAMPLE_PROFILE);

        verify(service).upsertTaxProfileForActor(TENANT, VICTIM, EMAIL, request);
        verify(service, never()).upsertTaxProfileForActor(eq(TENANT), eq("emp-hr"), any(), any());
    }

    @Test
    void wildcardUpsertHonoursBodyEmployeeId() {
        TaxProfileController controller =
                controllerFor(actor(null, List.of("*")));
        when(service.upsertTaxProfileForActor(any(), any(), any(), any()))
                .thenReturn(SAMPLE_PROFILE);
        var request = upsertRequest(VICTIM);

        assertThat(controller.upsertTaxProfile(request).data()).isEqualTo(SAMPLE_PROFILE);

        verify(service).upsertTaxProfileForActor(TENANT, VICTIM, EMAIL, request);
    }

    @Test
    void nonPrivilegedUpsertIgnoresBodyEmployeeIdAndUsesSessionEmployee() {
        TaxProfileController controller =
                controllerFor(actor(SELF, List.of("ess:access")));
        when(service.upsertTaxProfileForActor(any(), any(), any(), any()))
                .thenReturn(SAMPLE_PROFILE);
        var request = upsertRequest(VICTIM);

        assertThat(controller.upsertTaxProfile(request).data()).isEqualTo(SAMPLE_PROFILE);

        verify(service).upsertTaxProfileForActor(TENANT, SELF, EMAIL, request);
        verify(service, never()).upsertTaxProfileForActor(eq(TENANT), eq(VICTIM), any(), any());
    }

    @Test
    void privilegedUpsertWithBlankOrAbsentBodyEmployeeIdUsesSessionEmployee() {
        TaxProfileController controller =
                controllerFor(actor("emp-hr", List.of("payroll:process")));
        when(service.upsertTaxProfileForActor(any(), any(), any(), any()))
                .thenReturn(SAMPLE_PROFILE);
        var blankBody = upsertRequest("  ");
        var absentBody = upsertRequest(null);

        assertThat(controller.upsertTaxProfile(blankBody).data()).isEqualTo(SAMPLE_PROFILE);
        assertThat(controller.upsertTaxProfile(absentBody).data()).isEqualTo(SAMPLE_PROFILE);

        verify(service).upsertTaxProfileForActor(TENANT, "emp-hr", EMAIL, blankBody);
        verify(service).upsertTaxProfileForActor(TENANT, "emp-hr", EMAIL, absentBody);
    }

    @Test
    void wildcardProofListHonoursEmployeeFilter() {
        TaxProfileController controller =
                controllerFor(actor(null, List.of("*")));
        when(service.listInvestmentProofsForActorScoped(TENANT, VICTIM, FY))
                .thenReturn(List.of(SAMPLE));

        assertThat(controller.listInvestmentProofs(FY, VICTIM, null).data().get("rows"))
                .isEqualTo(List.of(SAMPLE));

        verify(service).listInvestmentProofsForActorScoped(TENANT, VICTIM, FY);
    }

    // ------------------------------------------------------------------
    // Task 5 (audit H-3): proof-list filter alignment, tax-profile list
    // self-forcing, and delete-proof blank-session rules. Privilege for
    // the proof-list filter is payroll:process OR payroll:read_all
    // (either honoured); delete keeps the Task-3 write rule (process
    // only for a blank session, read_all alone never grants it).
    // ------------------------------------------------------------------

    @Test
    void readAllOnlyProofListHonoursEmployeeFilter() {
        TaxProfileController controller =
                controllerFor(actor("emp-hr", List.of("payroll:read_all")));
        when(service.listInvestmentProofsForActorScoped(TENANT, VICTIM, FY))
                .thenReturn(List.of(SAMPLE));

        assertThat(controller.listInvestmentProofs(FY, VICTIM, null).data().get("rows"))
                .isEqualTo(List.of(SAMPLE));
        assertThat(controller.listInvestmentProofs(FY, null, VICTIM).data().get("rows"))
                .isEqualTo(List.of(SAMPLE));

        verify(service, times(2)).listInvestmentProofsForActorScoped(TENANT, VICTIM, FY);
    }

    @Test
    void unlinkedNonPrivilegedProofListWithoutFilterErrorsAndNeverCallsService() {
        TaxProfileController controller =
                controllerFor(actor(null, List.of("ess:access")));
        stubUnlinkedRequireEmployeeId();

        assertThatThrownBy(() -> controller.listInvestmentProofs(FY, null, null))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(service);
    }

    @Test
    void deleteProofUnlinkedNonPrivilegedErrorsAndNeverCallsService() {
        TaxProfileController controller =
                controllerFor(actor(null, List.of("ess:access")));
        stubUnlinkedRequireEmployeeId();

        assertThatThrownBy(() -> controller.deleteInvestmentProof("proof-1"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("not linked to an employee profile");
                });
        verifyNoInteractions(service);
    }

    @Test
    void deleteProofUnlinkedReadAllOnlyErrorsAndNeverCallsService() {
        // read_all alone does NOT grant delete (Task-5 ruling 5).
        TaxProfileController controller =
                controllerFor(actor(null, List.of("payroll:read_all")));
        stubUnlinkedRequireEmployeeId();

        assertThatThrownBy(() -> controller.deleteInvestmentProof("proof-1"))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(service);
    }

    @Test
    void deleteProofUnlinkedProcessPassesNullPrivilegedCleanup() {
        TaxProfileController controller =
                controllerFor(actor(null, List.of("payroll:process")));
        when(service.deleteInvestmentProofForActor(eq(TENANT), isNull(), eq("proof-1")))
                .thenReturn(SAMPLE);

        assertThat(controller.deleteInvestmentProof("proof-1").data()).isEqualTo(SAMPLE);

        verify(service).deleteInvestmentProofForActor(eq(TENANT), isNull(), eq("proof-1"));
    }

    @Test
    void deleteProofLinkedPassesSessionEmployeeForServiceOwnershipCheck() {
        // Literal Task-5 ruling 5: the blank-session exception is keyed on
        // a blank employee link; a linked caller (even with
        // payroll:process) passes their session id and the service
        // ownership check applies as defence-in-depth.
        TaxProfileController controller =
                controllerFor(actor("emp-hr", List.of("payroll:process")));
        when(service.deleteInvestmentProofForActor(TENANT, "emp-hr", "proof-1"))
                .thenReturn(SAMPLE);

        assertThat(controller.deleteInvestmentProof("proof-1").data()).isEqualTo(SAMPLE);

        verify(service).deleteInvestmentProofForActor(TENANT, "emp-hr", "proof-1");
        verify(service, never()).deleteInvestmentProofForActor(eq(TENANT), isNull(), any());
    }

    @Test
    void deleteProofLinkedNonPrivilegedPassesSessionEmployee() {
        TaxProfileController controller =
                controllerFor(actor(SELF, List.of("ess:access")));
        when(service.deleteInvestmentProofForActor(TENANT, SELF, "proof-1"))
                .thenReturn(SAMPLE);

        assertThat(controller.deleteInvestmentProof("proof-1").data()).isEqualTo(SAMPLE);

        verify(service).deleteInvestmentProofForActor(TENANT, SELF, "proof-1");
    }

    private static final TaxProfileListResponse SAMPLE_LIST = new TaxProfileListResponse(FY, List.of(),
            new TaxProfileListResponse.TaxProfileTotals(0, 0, BigDecimal.ZERO, BigDecimal.ZERO, 0));

    @Test
    void getTaxProfilesScopeAllNonPrivilegedLinkedForcesSelf() {
        TaxProfileController controller =
                controllerFor(actor(SELF, List.of("ess:access")));
        when(service.getTaxProfileList(TENANT, SELF, FY, "all")).thenReturn(SAMPLE_LIST);

        var result = controller.getTaxProfiles(FY, null, "all");

        assertThat(result.getBody()).isInstanceOfSatisfying(
                com.workzenhr.common.ApiResponse.class, body -> assertThat(body.data()).isEqualTo(SAMPLE_LIST));
        verify(service).getTaxProfileList(TENANT, SELF, FY, "all");
        verify(service, never()).getTaxProfileList(eq(TENANT), isNull(), any(), any());
    }

    @Test
    void getTaxProfilesScopeAllReadAllLinkedGetsWorkspaceNull() {
        TaxProfileController controller =
                controllerFor(actor("emp-hr", List.of("payroll:read_all")));
        when(service.getTaxProfileList(eq(TENANT), isNull(), eq(FY), eq("all"))).thenReturn(SAMPLE_LIST);

        var result = controller.getTaxProfiles(FY, null, "all");

        assertThat(result.getBody()).isInstanceOfSatisfying(
                com.workzenhr.common.ApiResponse.class, body -> assertThat(body.data()).isEqualTo(SAMPLE_LIST));
        verify(service).getTaxProfileList(eq(TENANT), isNull(), eq(FY), eq("all"));
        verify(service, never()).getTaxProfileList(eq(TENANT), eq("emp-hr"), any(), any());
    }

    @Test
    void getTaxProfilesNoScopeReadAllLinkedGetsWorkspaceNull() {
        // FE TaxProfilesTab (visible only to payroll:read_all) sends no scope.
        TaxProfileController controller =
                controllerFor(actor("emp-hr", List.of("payroll:read_all")));
        when(service.getTaxProfileList(eq(TENANT), isNull(), eq(FY), eq(null))).thenReturn(SAMPLE_LIST);

        var result = controller.getTaxProfiles(FY, null, null);

        assertThat(result.getBody()).isInstanceOfSatisfying(
                com.workzenhr.common.ApiResponse.class, body -> assertThat(body.data()).isEqualTo(SAMPLE_LIST));
        verify(service).getTaxProfileList(eq(TENANT), isNull(), eq(FY), eq(null));
    }

    @Test
    void getTaxProfilesMineReadAllLinkedGetsOwnId() {
        TaxProfileController controller =
                controllerFor(actor(SELF, List.of("payroll:read_all")));
        when(service.getTaxProfileList(TENANT, SELF, FY, "mine")).thenReturn(SAMPLE_LIST);

        var result = controller.getTaxProfiles(FY, null, "mine");

        assertThat(result.getBody()).isInstanceOfSatisfying(
                com.workzenhr.common.ApiResponse.class, body -> assertThat(body.data()).isEqualTo(SAMPLE_LIST));
        verify(service).getTaxProfileList(TENANT, SELF, FY, "mine");
        verify(service, never()).getTaxProfileList(eq(TENANT), isNull(), any(), any());
    }

    @Test
    void getTaxProfilesUnlinkedNonPrivilegedErrorsOnJsonAndCsvAndNeverCallsService() {
        TaxProfileController controller =
                controllerFor(actor(null, List.of("ess:access")));
        stubUnlinkedRequireEmployeeId();

        assertThatThrownBy(() -> controller.getTaxProfiles(FY, null, "all"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> controller.getTaxProfiles(FY, "csv", "all"))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(service);
    }

    @Test
    void getTaxProfilesCsvScopeAllNonPrivilegedLinkedForcesSelf() {
        TaxProfileController controller =
                controllerFor(actor(SELF, List.of("ess:access")));
        when(service.getTaxProfiles(TENANT, SELF, FY, "all")).thenReturn(List.of(SAMPLE_PROFILE));

        var result = controller.getTaxProfiles(FY, "csv", "all");

        assertThat(String.valueOf(result.getBody())).contains(VICTIM);
        verify(service).getTaxProfiles(TENANT, SELF, FY, "all");
        verify(service, never()).getTaxProfiles(eq(TENANT), isNull(), any(), any());
    }

    @Test
    void getTaxProfilesCsvReadAllGetsWorkspaceNull() {
        TaxProfileController controller =
                controllerFor(actor("emp-hr", List.of("payroll:read_all")));
        when(service.getTaxProfiles(eq(TENANT), isNull(), eq(FY), eq(null)))
                .thenReturn(List.of(SAMPLE_PROFILE));

        var result = controller.getTaxProfiles(FY, "csv", null);

        assertThat(String.valueOf(result.getBody())).contains(VICTIM);
        verify(service).getTaxProfiles(eq(TENANT), isNull(), eq(FY), eq(null));
    }
}
