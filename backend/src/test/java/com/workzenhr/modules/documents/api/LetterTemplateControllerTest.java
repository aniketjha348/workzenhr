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
import com.workzenhr.modules.documents.application.LetterTemplateCreateInput;
import com.workzenhr.modules.documents.application.LetterTemplateDTO;
import com.workzenhr.modules.documents.application.LetterTemplatePatchInput;
import com.workzenhr.modules.documents.application.LetterTemplateService;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * letters:manage gate (audit C-1) at the controller: template mutations ask
 * the session provider for {@code letters:manage} (which throws FORBIDDEN
 * for an employee holding only {@code letters:request}) and never reach the
 * service; reads stay session-only.
 */
class LetterTemplateControllerTest {

    private LetterTemplateService service;
    private CurrentUserProvider provider;
    private LetterTemplateController controller;

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("user-1", "tenant-1", "emp@example.com", "Emp", "EMPLOYEE",
                "ACTIVE", "emp-1", false, permissions, SessionScope.TENANT);
    }

    @BeforeEach
    void setUp() {
        service = mock(LetterTemplateService.class);
        provider = mock(CurrentUserProvider.class);
        TenantProfilePort tenantProfilePort = mock(TenantProfilePort.class);
        when(provider.requireTenantUser()).thenReturn(user(List.of("letters:request")));
        when(provider.requireTenantUser("letters:manage"))
                .thenThrow(new BusinessException("FORBIDDEN", 403,
                        "You do not have permission to perform this action."));
        when(tenantProfilePort.findById("tenant-1")).thenReturn(Optional.empty());
        controller = new LetterTemplateController(service, provider, tenantProfilePort);
    }

    @Test
    void createWithoutLettersManageForbiddenAndServiceUntouched() {
        BusinessException ex = assertThrows(BusinessException.class, () -> controller.create(
                new LetterTemplateCreateInput(
                        "Experience Letter", "EXPERIENCE", "Dear {{employeeName}}, thank you.", false, null)));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(service, never()).createLetterTemplate(any(), any());
    }

    @Test
    void patchWithoutLettersManageForbiddenAndServiceUntouched() {
        BusinessException ex = assertThrows(BusinessException.class, () -> controller.patch("tpl-1",
                new LetterTemplatePatchInput(null, null, null, false, null)));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(service, never()).patchLetterTemplate(any(), any(), any());
    }

    @Test
    void deleteWithoutLettersManageForbiddenAndServiceUntouched() {
        BusinessException ex = assertThrows(BusinessException.class, () -> controller.delete("tpl-1"));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(service, never()).deleteLetterTemplate(any(), any());
    }

    @Test
    void createWithLettersManageReachesService() {
        doReturn(user(List.of("letters:manage"))).when(provider).requireTenantUser("letters:manage");
        when(service.createLetterTemplate(any(), any())).thenReturn(
                new LetterTemplateDTO("tpl-1", "Experience Letter", "EXPERIENCE",
                        "Dear {{employeeName}}, thank you.", true, true));

        controller.create(new LetterTemplateCreateInput(
                "Experience Letter", "EXPERIENCE", "Dear {{employeeName}}, thank you.", null, null));

        verify(service).createLetterTemplate(any(), any());
    }

    @Test
    void listStaysSessionOnly() {
        when(service.listLetterTemplates(any())).thenReturn(List.of());

        controller.list();

        verify(provider).requireTenantUser();
        verify(provider, never()).requireTenantUser("letters:manage");
        verify(service).listLetterTemplates(any());
    }
}
