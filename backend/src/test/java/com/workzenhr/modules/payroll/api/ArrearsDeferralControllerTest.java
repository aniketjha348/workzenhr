package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.api.ArrearsDeferralController.DeferralCreateRequest;
import com.workzenhr.modules.payroll.application.PayrollArrearsAssembler;
import com.workzenhr.modules.payroll.application.PayrollArrearsAssembler.ArrearsDeferral;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * S5 deferral controller shell tests: session tenant/actor threading and
 * the permission gates (writes {@code payroll:process}, reads
 * {@code payroll:read_all}). The provider mock only answers for the exact
 * permission strings, so a wrong gate constant fails loudly (null actor).
 * Assembler semantics (404/upsert/consumption) are pinned in
 * {@code PayrollArrearsAssemblerDeferralTest}.
 */
class ArrearsDeferralControllerTest {

    static final String TENANT = "tenant-a";

    final PayrollArrearsAssembler assembler = mock(PayrollArrearsAssembler.class);
    final CurrentUserProvider provider = mock(CurrentUserProvider.class);
    final CurrentUser actor = new CurrentUser("user-1", TENANT, "hr@acme.test", "Hr", "ADMIN",
            "ACTIVE", null, false, List.of("*"), SessionScope.TENANT);
    final ArrearsDeferral sample = new ArrearsDeferral("def-1", TENANT, "ps-sep25", 2026, 12,
            "hold for audit", "hr@acme.test", LocalDateTime.now(), LocalDateTime.now());

    ArrearsDeferralController controller() {
        when(provider.requireTenantUser("payroll:process")).thenReturn(actor);
        when(provider.requireTenantUser("payroll:read_all")).thenReturn(actor);
        return new ArrearsDeferralController(assembler, provider);
    }

    @Test
    void postDelegatesWithSessionTenantAndActor() {
        when(assembler.deferSource(TENANT, "hr@acme.test", "ps-sep25", 2026, 12, "hold for audit"))
                .thenReturn(sample);

        var response = controller().deferSource(
                new DeferralCreateRequest("ps-sep25", 2026, 12, "hold for audit"));

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isEqualTo(sample);
        verify(assembler).deferSource(TENANT, "hr@acme.test", "ps-sep25", 2026, 12, "hold for audit");
    }

    @Test
    void deleteDelegatesRevert() {
        when(assembler.deleteDeferral(TENANT, "def-1")).thenReturn(sample);

        var response = controller().deleteDeferral("def-1");

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isEqualTo(sample);
        verify(assembler).deleteDeferral(TENANT, "def-1");
    }

    @Test
    void getDelegatesListBySource() {
        when(assembler.listDeferral(TENANT, "ps-sep25")).thenReturn(List.of(sample));

        var response = controller().listDeferrals("ps-sep25");

        assertThat(response.success()).isTrue();
        assertThat(response.data()).containsExactly(sample);
        verify(assembler).listDeferral(TENANT, "ps-sep25");
    }

    @Test
    void missingProcessPermissionRefusesBeforeAssembler() {
        when(provider.requireTenantUser("payroll:process"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:process"));
        ArrearsDeferralController controller = new ArrearsDeferralController(assembler, provider);

        assertThatThrownBy(() -> controller.deferSource(
                new DeferralCreateRequest("ps-sep25", 2026, 12, "hold")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
        verify(assembler, never()).deferSource(any(), any(), any(), any(), any(), any());
    }
}
