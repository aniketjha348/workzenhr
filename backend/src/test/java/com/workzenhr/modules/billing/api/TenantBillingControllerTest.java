package com.workzenhr.modules.billing.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.billing.application.PaymentListResponseDTO;
import com.workzenhr.modules.billing.application.TenantBillingChangeRequest;
import com.workzenhr.modules.billing.application.TenantBillingChangeResultDTO;
import com.workzenhr.modules.billing.application.TenantBillingConfirmRequest;
import com.workzenhr.modules.billing.application.TenantBillingQuoteDTO;
import com.workzenhr.modules.billing.application.TenantBillingQuoteRequest;
import com.workzenhr.modules.billing.application.TenantBillingService;
import com.workzenhr.modules.billing.application.TenantBillingSummaryDTO;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tenant billing controller: every endpoint goes through the dedicated
 * {@code billing:manage} permission, and tenant/actor always come from the
 * session.
 */
class TenantBillingControllerTest {

    private TenantBillingService service;
    private CurrentUserProvider provider;
    private TenantBillingController controller;

    private static final CurrentUser OWNER = new CurrentUser(
            "user-1", "tenant-4", "owner@acme.test", "Owner", "OWNER", "ACTIVE", "emp-1",
            false, List.of("*"), SessionScope.TENANT);

    private static TenantBillingSummaryDTO summary() {
        return new TenantBillingSummaryDTO(
                "sub-1", "plan-1", "professional", "Professional", "ACTIVE", "MONTHLY", 10,
                null, null, null, null, false, null, null, null, null,
                5, 25, 20, true, null);
    }

    @BeforeEach
    void setUp() {
        service = mock(TenantBillingService.class);
        provider = mock(CurrentUserProvider.class);
        controller = new TenantBillingController(service, provider);
        when(provider.requireTenantUser("billing:manage")).thenReturn(OWNER);
    }

    @Test
    void summaryUsesTheDedicatedPermissionAndSessionTenant() {
        when(service.summary("tenant-4")).thenReturn(summary());

        TenantBillingSummaryDTO result = controller.summary().data();

        verify(provider).requireTenantUser("billing:manage");
        verify(service).summary("tenant-4");
        assertThat(result.planKey()).isEqualTo("professional");
    }

    @Test
    void changePassesTheSessionActorNeverARequestActor() {
        TenantBillingChangeRequest request =
                new TenantBillingChangeRequest("business", 12, "YEARLY");
        TenantBillingChangeResultDTO result = new TenantBillingChangeResultDTO(
                "APPLIED", summary(), null, null, null, null, 0, "ok");
        when(service.change("tenant-4", request, "owner@acme.test", "OWNER")).thenReturn(result);

        assertThat(controller.change(request).data().mode()).isEqualTo("APPLIED");

        verify(provider).requireTenantUser("billing:manage");
        verify(service).change("tenant-4", request, "owner@acme.test", "OWNER");
    }

    @Test
    void confirmUsesTheSessionTenant() {
        TenantBillingConfirmRequest request = new TenantBillingConfirmRequest(
                "plink_1", "upgrade_1", "paid", "pay_1", "sig");
        when(service.confirm("tenant-4", request)).thenReturn(summary());

        controller.confirm(request);

        verify(provider).requireTenantUser("billing:manage");
        verify(service).confirm("tenant-4", request);
    }

    @Test
    void everyReadAndLifecycleEndpointGoesThroughTheBillingPermission() {
        when(service.plans("tenant-4")).thenReturn(List.of());
        when(service.quote(eq("tenant-4"), any())).thenReturn(new TenantBillingQuoteDTO(
                "professional", "Professional", "MONTHLY", 10,
                100_000, 0, 100_000, "INR", false, null));
        when(service.cancel("tenant-4", "owner@acme.test", "OWNER")).thenReturn(summary());
        when(service.resume("tenant-4", "owner@acme.test", "OWNER")).thenReturn(summary());
        when(service.invoices("tenant-4", 1, 15))
                .thenReturn(new PaymentListResponseDTO(List.of(), 0, 1, 15));

        controller.plans();
        controller.quote(new TenantBillingQuoteRequest("professional", 10, "MONTHLY"));
        controller.cancel();
        controller.resume();
        controller.invoices(1, 15);

        verify(provider, times(5)).requireTenantUser("billing:manage");
    }
}
