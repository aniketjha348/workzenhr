package com.workzenhr.modules.payroll.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.application.ContractorPayslipResponse;
import com.workzenhr.modules.payroll.application.ContractorService;
import com.workzenhr.modules.payroll.application.ContractorSessionExchangeRequest;
import com.workzenhr.modules.payroll.application.ContractorSessionExchangeResponse;
import com.workzenhr.modules.payroll.application.ContractorSessionLogoutResponse;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Public contractor session controller (Wave U3): thin delegation with
 * the exchange-token precedence pinned — the {@code X-Contractor-Token}
 * header wins over the body token, the body is the fallback transport,
 * and neither-present reaches the service as null (its generic 403).
 */
class PublicContractorSessionControllerTest {

    private ContractorService contractorService;
    private PublicContractorSessionController controller;

    @BeforeEach
    void setUp() {
        contractorService = mock(ContractorService.class);
        controller = new PublicContractorSessionController(contractorService);
    }

    @Test
    void exchangePrefersHeaderTokenOverBodyToken() {
        ContractorSessionExchangeResponse expected =
                new ContractorSessionExchangeResponse("session-raw", "Asha", OffsetDateTime.now().plusHours(12));
        when(contractorService.exchangePortalSession("header-token")).thenReturn(expected);

        ApiResponse<ContractorSessionExchangeResponse> resp = controller.exchangeSession(
                "header-token", new ContractorSessionExchangeRequest("body-token"));

        assertEquals(expected, resp.data());
        verify(contractorService).exchangePortalSession("header-token");
    }

    @Test
    void exchangeFallsBackToBodyTokenWhenHeaderBlank() {
        ContractorSessionExchangeResponse expected =
                new ContractorSessionExchangeResponse("session-raw", "Asha", OffsetDateTime.now().plusHours(12));
        when(contractorService.exchangePortalSession("body-token")).thenReturn(expected);

        ApiResponse<ContractorSessionExchangeResponse> resp = controller.exchangeSession(
                " ", new ContractorSessionExchangeRequest("body-token"));

        assertEquals(expected, resp.data());
        verify(contractorService).exchangePortalSession("body-token");
    }

    @Test
    void exchangeWithoutAnyTokenDelegatesNullAndSurfacesTheGeneric403() {
        when(contractorService.exchangePortalSession(null))
                .thenThrow(new BusinessException("FORBIDDEN", 403,
                        "Contractor portal token is missing or invalid."));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.exchangeSession(null, null));
        assertEquals(403, ex.status());
        verify(contractorService).exchangePortalSession(null);
    }

    @Test
    void sessionPayslipsAndLogoutDelegateHeaderAndFilters() {
        List<ContractorPayslipResponse> rows = List.of();
        when(contractorService.listOwnPayslipsByPortalSession("sess", 2026, 11)).thenReturn(rows);
        when(contractorService.logoutPortalSession("sess"))
                .thenReturn(new ContractorSessionLogoutResponse(true));

        assertEquals(rows, controller.listOwnPayslipsBySession("sess", 2026, 11).data());
        assertEquals(true, controller.logoutSession("sess").data().ok());
        verify(contractorService).listOwnPayslipsByPortalSession("sess", 2026, 11);
        verify(contractorService).logoutPortalSession("sess");
    }
}
