package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.InvestmentProofResponse;
import com.workzenhr.modules.payroll.application.TaxProfileResponse;
import com.workzenhr.modules.payroll.application.TaxProfileService;
import com.workzenhr.modules.payroll.application.TaxProfileUpsertRequest;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tax-profile controller shell tests (audit C-2): the proof list must only
 * honour a client-supplied {@code employeeId}/{@code employeeIdFilter} when
 * the caller holds {@code payroll:process} (or {@code "*"}); otherwise the
 * effective employee is the session employee, even when that is blank. The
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

    @Test
    void nonPrivilegedProofListWithBlankSessionEmployeeStaysBlankDespiteFilter() {
        // Task-5 linkage case: effective employee stays blank; the service's
        // tenant-wide fallback for blank is intentionally unchanged here.
        TaxProfileController controller =
                controllerFor(actor(null, List.of("ess:access")));
        when(service.listInvestmentProofsForActorScoped(eq(TENANT), isNull(), eq(FY)))
                .thenReturn(List.of(SAMPLE));

        var result = controller.listInvestmentProofs(FY, VICTIM, VICTIM);

        assertThat(result.data().get("rows")).isEqualTo(List.of(SAMPLE));
        verify(service).listInvestmentProofsForActorScoped(eq(TENANT), isNull(), eq(FY));
        verify(service, never()).listInvestmentProofsForActorScoped(eq(TENANT), eq(VICTIM), any());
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
}
