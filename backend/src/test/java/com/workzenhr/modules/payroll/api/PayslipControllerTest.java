package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.PageResponse;
import com.workzenhr.modules.payroll.application.PayslipArrearsResponse;
import com.workzenhr.modules.payroll.application.PayslipResponse;
import com.workzenhr.modules.payroll.application.PayslipService;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Payslip controller shell tests (audit H-3): the effective employee passed
 * to {@code PayslipService} is computed HERE from permissions, mirroring
 * TaxProfileController (Task 3 pattern). {@code payroll:read_all} (or
 * {@code "*"}) is the workspace privilege: explicit {@code scope=all} passes
 * {@code null} (authorized workspace); explicit {@code mine}/{@code self}
 * narrows a linked privileged caller to their own id. Everyone else is
 * bound to their session employee via {@code requireEmployeeId()} when
 * unlinked, so an unlinked low-privilege login can never reach the service
 * with a blank/wildcard scope. The service treats null as the authorized
 * workspace scope (see PayslipServiceImpl javadoc); scope/runId pass through
 * unchanged.
 */
class PayslipControllerTest {

    private static final String TENANT = "tenant-a";
    private static final String SELF = "emp-self";
    private static final String HR = "emp-hr";
    private static final String PAYSLIP_ID = "ps-1";
    private static final String RUN_ID = "run-1";

    private final PayslipService service = mock(PayslipService.class);
    private final CurrentUserProvider provider = mock(CurrentUserProvider.class);

    private static final PayslipResponse SAMPLE = mock(PayslipResponse.class);
    private static final PayslipArrearsResponse SAMPLE_ARREARS =
            new PayslipArrearsResponse(PAYSLIP_ID, RUN_ID, "emp-victim", false, List.of());
    private static final PageResponse<PayslipResponse> EMPTY_PAGE =
            new PageResponse<>(List.of(), 1, 100, 0L);

    private static CurrentUser actor(String employeeId, List<String> permissions) {
        return new CurrentUser("user-1", TENANT, "self@acme.test", "Self", "EMPLOYEE",
                "ACTIVE", employeeId, false, permissions, SessionScope.TENANT);
    }

    private PayslipController controllerFor(CurrentUser actor) {
        when(provider.requireTenantUser()).thenReturn(actor);
        return new PayslipController(service, provider);
    }

    /** Mirrors CurrentUserProviderImpl.requireEmployeeId() for an unlinked login. */
    private void stubUnlinkedRequireEmployeeId() {
        when(provider.requireEmployeeId()).thenThrow(new BusinessException(
                ErrorCodes.VALIDATION_FAILED, 400,
                "Your account is not linked to an employee profile."));
    }

    // ------------------------------------------------------------------
    // Unlinked, non-privileged: standard requireEmployeeId error, service
    // must never be called (never with a blank/wildcard scope).
    // ------------------------------------------------------------------

    @Test
    void unlinkedLowPrivilegeListErrorsAndNeverCallsService() {
        PayslipController controller = controllerFor(actor(null, List.of("ess:access")));
        stubUnlinkedRequireEmployeeId();

        assertThatThrownBy(() -> controller.listPayslips(null, "all", null, 1, 100))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("not linked to an employee profile");
                });
        verifyNoInteractions(service);
    }

    @Test
    void unlinkedLowPrivilegeListWithRunIdErrorsAndNeverCallsService() {
        PayslipController controller = controllerFor(actor(null, List.of("ess:access")));
        stubUnlinkedRequireEmployeeId();

        assertThatThrownBy(() -> controller.listPayslips(RUN_ID, null, null, 1, 100))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(service);
    }

    @Test
    void unlinkedLowPrivilegeSingleGetAndArrearsErrorAndNeverCallService() {
        PayslipController controller = controllerFor(actor(null, List.of("ess:access")));
        stubUnlinkedRequireEmployeeId();

        assertThatThrownBy(() -> controller.getPayslip(PAYSLIP_ID))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> controller.getPayslipArrears(PAYSLIP_ID))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(service);
    }

    // ------------------------------------------------------------------
    // Linked, non-privileged: own id in every scope (scope=all is NOT
    // honoured without payroll:read_all).
    // ------------------------------------------------------------------

    @Test
    void linkedEmployeeScopeAllGetsOwnIdNotWorkspace() {
        PayslipController controller = controllerFor(actor(SELF, List.of("ess:access")));
        when(service.listPayslipsForActor(TENANT, SELF, null, "ALL", 1, 100))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, "ALL", null, 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(TENANT, SELF, null, "ALL", 1, 100);
        verify(service, never()).listPayslipsForActor(eq(TENANT), isNull(), any(), any(), any(), any());
    }

    @Test
    void linkedEmployeeRunScopedListKeepsOwnIdAndRunId() {
        PayslipController controller = controllerFor(actor(SELF, List.of("ess:access")));
        when(service.listPayslipsForActor(TENANT, SELF, RUN_ID, null, 1, 100))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(RUN_ID, null, null, 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(TENANT, SELF, RUN_ID, null, 1, 100);
    }

    @Test
    void nonPrivilegedSingleGetAndArrearsUseSessionEmployee() {
        PayslipController controller = controllerFor(actor(SELF, List.of("ess:access")));
        when(service.getPayslipForActor(TENANT, SELF, PAYSLIP_ID)).thenReturn(SAMPLE);
        when(service.getPayslipArrearsForActor(TENANT, SELF, PAYSLIP_ID)).thenReturn(SAMPLE_ARREARS);

        assertThat(controller.getPayslip(PAYSLIP_ID).data()).isSameAs(SAMPLE);
        assertThat(controller.getPayslipArrears(PAYSLIP_ID).data()).isEqualTo(SAMPLE_ARREARS);

        verify(service, never()).getPayslipForActor(eq(TENANT), isNull(), any());
        verify(service, never()).getPayslipArrearsForActor(eq(TENANT), isNull(), any());
    }

    // ------------------------------------------------------------------
    // Privileged (payroll:read_all / "*"): scope=all or a run-scoped /
    // default read passes null (authorized workspace); explicit
    // mine/self narrows a LINKED privileged caller to their own id.
    // DOCUMENTED DECISION: an UNLINKED privileged caller asking for
    // mine/self also passes null — they hold read_all, have no personal
    // payslips to narrow to, and the FE "My payslips" tab for an
    // unlinked payroll admin previously (and still) shows the workspace
    // they are authorized for; erroring would break that tab for the
    // common unlinked-admin login. Non-privileged unlinked callers
    // still get the requireEmployeeId() error above.
    // ------------------------------------------------------------------

    @Test
    void readAllScopeAllGetsNullWorkspace() {
        PayslipController controller = controllerFor(actor(HR, List.of("payroll:read_all")));
        when(service.listPayslipsForActor(TENANT, null, null, "all", 1, 100))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, "all", null, 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq("all"), eq(1), eq(100));
        verify(service, never()).listPayslipsForActor(eq(TENANT), eq(HR), any(), any(), any(), any());
    }

    @Test
    void readAllExplicitEmployeeIdNarrowsListToThatEmployee() {
        PayslipController controller = controllerFor(actor(HR, List.of("payroll:read_all")));
        when(service.listPayslipsForActor(TENANT, "emp-9", null, "all", 1, 100))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, "all", " emp-9 ", 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(TENANT, "emp-9", null, "all", 1, 100);
    }

    @Test
    void nonPrivilegedEmployeeIdParamIsIgnoredAndBoundToSelf() {
        PayslipController controller = controllerFor(actor(SELF, List.of("ess:access")));
        when(service.listPayslipsForActor(TENANT, SELF, null, "all", 1, 100))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, "all", "emp-9", 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(TENANT, SELF, null, "all", 1, 100);
    }

    @Test
    void readAllMineScopeIgnoresEmployeeIdParam() {
        PayslipController controller = controllerFor(actor(SELF, List.of("payroll:read_all")));
        when(service.listPayslipsForActor(TENANT, SELF, null, "mine", 1, 100))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, "mine", "emp-9", 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(TENANT, SELF, null, "mine", 1, 100);
    }

    @Test
    void readAllScopeAllUppercaseGetsNullWorkspace() {
        PayslipController controller = controllerFor(actor(null, List.of("payroll:read_all")));
        when(service.listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq("ALL"), eq(1), eq(100)))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, "ALL", null, 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq("ALL"), eq(1), eq(100));
    }

    @Test
    void readAllNoScopeDefaultsToWorkspace() {
        PayslipController controller = controllerFor(actor(HR, List.of("payroll:read_all")));
        when(service.listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq(null), eq(1), eq(100)))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, null, null, 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq(null), eq(1), eq(100));
    }

    @Test
    void readAllRunScopedListGetsNullWorkspaceWithRunIdPreserved() {
        PayslipController controller = controllerFor(actor(HR, List.of("payroll:read_all")));
        when(service.listPayslipsForActor(eq(TENANT), isNull(), eq(RUN_ID), eq(null), eq(1), eq(100)))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(RUN_ID, null, null, 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(eq(TENANT), isNull(), eq(RUN_ID), eq(null), eq(1), eq(100));
    }

    @Test
    void readAllMineLinkedGetsOwnId() {
        PayslipController controller = controllerFor(actor(SELF, List.of("payroll:read_all")));
        when(service.listPayslipsForActor(TENANT, SELF, null, "mine", 1, 100))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, "mine", null, 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(TENANT, SELF, null, "mine", 1, 100);
        verify(service, never()).listPayslipsForActor(eq(TENANT), isNull(), any(), any(), any(), any());
    }

    @Test
    void readAllMineUnlinkedGetsNullWorkspaceDocumentedDecision() {
        PayslipController controller = controllerFor(actor(null, List.of("payroll:read_all")));
        when(service.listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq("mine"), eq(1), eq(100)))
                .thenReturn(EMPTY_PAGE);

        assertThat(controller.listPayslips(null, "mine", null, 1, 100).data()).isEqualTo(EMPTY_PAGE);

        verify(service).listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq("mine"), eq(1), eq(100));
    }

    @Test
    void readAllSingleGetOtherEmployeePassesNull() {
        PayslipController controller = controllerFor(actor(HR, List.of("payroll:read_all")));
        when(service.getPayslipForActor(eq(TENANT), isNull(), eq(PAYSLIP_ID))).thenReturn(SAMPLE);

        assertThat(controller.getPayslip(PAYSLIP_ID).data()).isSameAs(SAMPLE);

        verify(service).getPayslipForActor(eq(TENANT), isNull(), eq(PAYSLIP_ID));
        verify(service, never()).getPayslipForActor(eq(TENANT), eq(HR), any());
    }

    @Test
    void readAllArrearsPassesNull() {
        PayslipController controller = controllerFor(actor(HR, List.of("payroll:read_all")));
        when(service.getPayslipArrearsForActor(eq(TENANT), isNull(), eq(PAYSLIP_ID)))
                .thenReturn(SAMPLE_ARREARS);

        assertThat(controller.getPayslipArrears(PAYSLIP_ID).data()).isEqualTo(SAMPLE_ARREARS);

        verify(service).getPayslipArrearsForActor(eq(TENANT), isNull(), eq(PAYSLIP_ID));
    }

    @Test
    void wildcardScopeAllGetsNullWorkspace() {
        PayslipController controller = controllerFor(actor(SELF, List.of("*")));
        when(service.listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq("all"), eq(1), eq(100)))
                .thenReturn(EMPTY_PAGE);
        when(service.getPayslipForActor(eq(TENANT), isNull(), eq(PAYSLIP_ID))).thenReturn(SAMPLE);

        assertThat(controller.listPayslips(null, "all", null, 1, 100).data()).isEqualTo(EMPTY_PAGE);
        assertThat(controller.getPayslip(PAYSLIP_ID).data()).isSameAs(SAMPLE);

        verify(service).listPayslipsForActor(eq(TENANT), isNull(), eq(null), eq("all"), eq(1), eq(100));
        verify(service).getPayslipForActor(eq(TENANT), isNull(), eq(PAYSLIP_ID));
    }
}
