package com.workzenhr.modules.documents.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.documents.application.DocumentAccessTrailPageResponse;
import com.workzenhr.modules.documents.application.DocumentAccessTrailService;
import com.workzenhr.modules.documents.application.DocumentExpiryService;
import com.workzenhr.modules.documents.application.DocumentSignatureService;
import com.workzenhr.modules.documents.application.DocumentVersionDTO;
import com.workzenhr.modules.documents.application.DocumentVersionService;
import com.workzenhr.modules.documents.application.EmployeeDocumentVaultService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Permission gates and multipart plumbing for the issue #116 lifecycle routes. */
class DocumentLifecycleControllerTest {

    private CurrentUserProvider provider;
    private DocumentVersionService versionService;
    private DocumentSignatureService signatureService;
    private DocumentLifecycleController controller;

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("user-1", "tenant-1", "hr@example.com", "HR", "HR_ADMIN",
                "ACTIVE", "emp-hr", false, permissions, SessionScope.TENANT);
    }

    @BeforeEach
    void setUp() {
        provider = mock(CurrentUserProvider.class);
        versionService = mock(DocumentVersionService.class);
        signatureService = mock(DocumentSignatureService.class);
        controller = new DocumentLifecycleController(
                provider, versionService, mock(DocumentExpiryService.class),
                mock(DocumentAccessTrailService.class), signatureService,
                mock(EmployeeDocumentVaultService.class));
        when(provider.requireTenantUser()).thenReturn(user(List.of()));
        when(provider.requireTenantUser("documents:write")).thenReturn(user(List.of("documents:write")));
    }

    @Test
    void uploadVersionRequiresDocumentsWrite() {
        when(provider.requireTenantUser("documents:write"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "denied"));
        MockMultipartFile file = new MockMultipartFile(
                "file", "a.pdf", "application/pdf", "%PDF-1.7".getBytes(StandardCharsets.UTF_8));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.uploadVersion("doc-1", file, "renewed"));
        assertEquals("FORBIDDEN", ex.errorCode());
        verify(versionService, never()).uploadNewVersion(any(), any(), any(), any(), any(), any());
    }

    @Test
    void uploadVersionDelegatesWithFileMetadata() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "a.pdf", "application/pdf", "%PDF-1.7".getBytes(StandardCharsets.UTF_8));
        when(versionService.uploadNewVersion(any(), eq("doc-1"), eq("a.pdf"),
                eq("application/pdf"), any(), eq("renewed")))
                .thenReturn(new DocumentVersionDTO("v2", "doc-1", 2, "Contract", 8L,
                        "application/pdf", "hr@example.com", "renewed", "2026-01-02T00:00:00Z", true));

        DocumentVersionDTO dto = controller.uploadVersion("doc-1", file, "renewed").data();

        assertEquals(2, dto.versionNumber());
        assertEquals(true, dto.current());
    }

    @Test
    void uploadVersionRejectsEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[0]);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.uploadVersion("doc-1", empty, null));
        assertEquals("Attach a file under the `file` field.", ex.getMessage());
    }

    @Test
    void categoriesExposeRetentionTaxonomy() {
        var categories = controller.categories().data();
        assertEquals(6, categories.size());
        var idProof = categories.stream().filter(c -> c.value().equals("ID_PROOF")).findFirst().orElseThrow();
        assertEquals(true, idProof.requiresExpiry());
        assertEquals(36, idProof.retentionMonths());
    }

    @Test
    void accessLogsDelegateToTrailService() {
        DocumentAccessTrailService trail = mock(DocumentAccessTrailService.class);
        controller = new DocumentLifecycleController(provider, versionService,
                mock(DocumentExpiryService.class), trail, signatureService,
                mock(EmployeeDocumentVaultService.class));
        when(trail.search(any(), any())).thenReturn(new DocumentAccessTrailPageResponse(List.of(), 0, 1, 25));

        DocumentAccessTrailPageResponse response = controller.accessLogs(null, null, null, 1, 25).data();

        assertEquals(0, response.total());
        verify(trail).search(any(), any());
    }
}
