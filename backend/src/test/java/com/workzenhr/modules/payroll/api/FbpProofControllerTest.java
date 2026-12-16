package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.FbpProofResponse;
import com.workzenhr.modules.payroll.application.FbpProofReviewRequest;
import com.workzenhr.modules.payroll.application.FbpProofService;
import com.workzenhr.modules.payroll.application.FbpProofSubmitRequest;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * FBP proof controller shell tests (slice T1): session tenant/actor
 * threading, ESS session-employee forcing and the permission gates (HR
 * list {@code payroll:read_all}; approve/reject {@code payroll:process}).
 * The provider mock only answers for the exact permission strings, so a
 * wrong gate constant fails loudly. Service semantics are pinned in
 * {@code FbpProofServiceImplTest}.
 */
class FbpProofControllerTest {

    static final String TENANT = "tenant-a";

    final FbpProofService service = mock(FbpProofService.class);
    final CurrentUserProvider provider = mock(CurrentUserProvider.class);
    final CurrentUser actor = new CurrentUser("user-1", TENANT, "hr@acme.test", "Hr", "ADMIN",
            "ACTIVE", null, false, List.of("*"), SessionScope.TENANT);
    final FbpProofResponse sample = new FbpProofResponse("proof-1", "emp-1", "plan-1", "comp-fuel",
            "FUEL", "REIMBURSEMENT", "2026-27", new BigDecimal("6000"), null, null, "PENDING",
            null, "emp@acme.test", null, null, null, null);

    FbpProofController controller() {
        when(provider.requireTenantUser()).thenReturn(actor);
        when(provider.requireTenantUser("payroll:process")).thenReturn(actor);
        when(provider.requireTenantUser("payroll:read_all")).thenReturn(actor);
        when(provider.requireEmployeeId()).thenReturn("emp-self");
        return new FbpProofController(service, provider);
    }

    @Test
    void essSubmitAndListDelegateWithSessionEmployee() {
        when(service.submitOwnProof(TENANT, "emp-self", "hr@acme.test",
                new FbpProofSubmitRequest("plan-1", "comp-fuel", new BigDecimal("6000"), "2026-27")))
                .thenReturn(sample);
        when(service.listOwnProofs(TENANT, "emp-self", "2026-27")).thenReturn(List.of(sample));

        var controller = controller();
        assertThat(controller.submitOwnProof(
                new FbpProofSubmitRequest("plan-1", "comp-fuel", new BigDecimal("6000"), "2026-27")).data())
                .isEqualTo(sample);
        assertThat(controller.listOwnProofs("2026-27").data()).containsExactly(sample);
    }

    @Test
    void hrListAndReviewDelegateWithSessionTenantAndActor() {
        when(service.listProofs(TENANT, "emp-1", "2026-27", "PENDING")).thenReturn(List.of(sample));
        var review = new FbpProofReviewRequest(new BigDecimal("3000"), "ok");
        when(service.approveProof(TENANT, "hr@acme.test", "proof-1", review)).thenReturn(sample);
        when(service.rejectProof(TENANT, "hr@acme.test", "proof-1", review)).thenReturn(sample);

        var controller = controller();
        assertThat(controller.listProofs("emp-1", "2026-27", "PENDING").data()).containsExactly(sample);
        assertThat(controller.approveProof("proof-1", review).data()).isEqualTo(sample);
        assertThat(controller.rejectProof("proof-1", review).data()).isEqualTo(sample);
    }

    @Test
    void missingProcessPermissionRefusesReviewBeforeService() {
        when(provider.requireTenantUser("payroll:process"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:process"));
        var controller = new FbpProofController(service, provider);

        assertThatThrownBy(() -> controller.approveProof("proof-1", null))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
        assertThatThrownBy(() -> controller.rejectProof("proof-1", null))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
        verify(service, never()).approveProof(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
        verify(service, never()).rejectProof(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void missingReadAllPermissionRefusesHrListBeforeService() {
        when(provider.requireTenantUser("payroll:read_all"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:read_all"));
        var controller = new FbpProofController(service, provider);

        assertThatThrownBy(() -> controller.listProofs("emp-1", null, null))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
        verify(service, never()).listProofs(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }
}
