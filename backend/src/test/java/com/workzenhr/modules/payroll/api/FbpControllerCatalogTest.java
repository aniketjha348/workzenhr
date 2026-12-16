package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.FbpCatalogResponse;
import com.workzenhr.modules.payroll.application.FbpService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Wave U1 catalog controller shell tests: the ESS catalog gate is tenant
 * session + linked employee ONLY (the /me pattern) -- deliberately NO
 * {@code payroll:read_all} -- and an unlinked session user is refused by
 * {@code requireEmployeeId()} with the same 400 as the own-allocation
 * routes, before the service is ever called. Service semantics are pinned
 * in {@code FbpCatalogServiceImplTest}.
 */
class FbpControllerCatalogTest {

    static final String TENANT = "tenant-a";

    final FbpService service = mock(FbpService.class);
    final CurrentUserProvider provider = mock(CurrentUserProvider.class);
    final CurrentUser actor = new CurrentUser("user-1", TENANT, "emp@acme.test", "Emp", "EMPLOYEE",
            "ACTIVE", "emp-self", false, List.of(), SessionScope.TENANT);
    final List<FbpCatalogResponse> sample = List.of(new FbpCatalogResponse("plan-1", "Standard FBP",
            List.of(new FbpCatalogResponse.Head("comp-fuel", "FUEL", "Fuel Reimbursement",
                    "REIMBURSEMENT", new BigDecimal("8000"), false))));

    @Test
    void catalogDelegatesWithSessionEmployeeAndNeedsNoReadAll() {
        when(provider.requireTenantUser()).thenReturn(actor);
        // If the endpoint asked for payroll:read_all this stub would refuse it.
        when(provider.requireTenantUser("payroll:read_all"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:read_all"));
        when(provider.requireEmployeeId()).thenReturn("emp-self");
        when(service.listCatalog(TENANT, "emp-self")).thenReturn(sample);

        var controller = new FbpController(service, provider);

        assertThat(controller.listOwnCatalog().data()).isEqualTo(sample);
        verify(service).listCatalog(TENANT, "emp-self");
    }

    @Test
    void unlinkedSessionUserIsRefusedBeforeService() {
        when(provider.requireTenantUser()).thenReturn(actor);
        // The real requireEmployeeId outcome for an unlinked account.
        when(provider.requireEmployeeId()).thenThrow(new BusinessException(
                "VALIDATION_FAILED", 400, "Your account is not linked to an employee profile."));
        var controller = new FbpController(service, provider);

        assertThatThrownBy(() -> controller.listOwnCatalog())
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("not linked to an employee profile");
                });
        verify(service, never()).listCatalog(anyString(), anyString());
    }
}
