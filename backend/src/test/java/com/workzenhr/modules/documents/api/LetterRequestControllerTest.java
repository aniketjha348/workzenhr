package com.workzenhr.modules.documents.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.documents.application.LetterRequestActionInput;
import com.workzenhr.modules.documents.application.LetterRequestCreateInput;
import com.workzenhr.modules.documents.application.LetterRequestDTO;
import com.workzenhr.modules.documents.application.LetterRequestService;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * letters:manage gate (audit C-1) at the controller: PATCH act asks the
 * session provider for {@code letters:manage} (which throws FORBIDDEN for
 * an employee holding only {@code letters:request}) and never reaches the
 * service; reads and create-request stay session-only.
 */
class LetterRequestControllerTest {

    private LetterRequestService service;
    private CurrentUserProvider provider;
    private LetterRequestController controller;

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("user-1", "tenant-1", "emp@example.com", "Emp", "EMPLOYEE",
                "ACTIVE", "emp-1", false, permissions, SessionScope.TENANT);
    }

    @BeforeEach
    void setUp() {
        service = mock(LetterRequestService.class);
        provider = mock(CurrentUserProvider.class);
        TenantProfilePort tenantProfilePort = mock(TenantProfilePort.class);
        when(provider.requireTenantUser()).thenReturn(user(List.of("letters:request")));
        when(provider.requireTenantUser("letters:manage"))
                .thenThrow(new BusinessException("FORBIDDEN", 403,
                        "You do not have permission to perform this action."));
        when(tenantProfilePort.findById("tenant-1")).thenReturn(Optional.empty());
        controller = new LetterRequestController(service, provider, tenantProfilePort);
    }

    @Test
    void actWithoutLettersManageForbiddenAndServiceUntouched() {
        BusinessException ex = assertThrows(BusinessException.class, () -> controller.act("req-1",
                new LetterRequestActionInput("issue", null)));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(service, never()).actOnLetterRequest(any(), any(), any());
    }

    @Test
    void actWithLettersManageReachesService() {
        doReturn(user(List.of("letters:manage"))).when(provider).requireTenantUser("letters:manage");
        when(service.actOnLetterRequest(any(), any(), any())).thenReturn(
                new LetterRequestDTO("req-1", "emp-1", null, null, "tpl-1", "Experience Letter",
                        "EXPERIENCE", false, "ISSUED", null, "hr@example.com", null, null,
                        "body", "LTR-2026-0001", null, null));

        controller.act("req-1", new LetterRequestActionInput("issue", null));

        verify(service).actOnLetterRequest(any(), any(), any());
    }

    @Test
    void createRequestStaysSessionOnly() {
        when(service.createLetterRequest(any(), any(), any())).thenReturn(
                new LetterRequestDTO("req-1", "emp-1", null, null, "tpl-1", "Experience Letter",
                        "EXPERIENCE", true, "PENDING", null, null, null, null,
                        null, null, null, null));

        controller.create(new LetterRequestCreateInput("tpl-1", null));

        verify(provider).requireTenantUser();
        verify(provider, never()).requireTenantUser("letters:manage");
        verify(service).createLetterRequest(any(), any(), any());
    }
}
