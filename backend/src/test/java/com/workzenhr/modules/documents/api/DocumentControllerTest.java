package com.workzenhr.modules.documents.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.documents.application.DocumentDownloadResult;
import com.workzenhr.modules.documents.application.DocumentService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Final fix wave: the download access-log IP comes from the container-resolved
 * {@code getRemoteAddr()} only (same rationale as the T6 rate-limit filters —
 * native forward-headers resolves the real client behind a trusted proxy and a
 * direct client cannot spoof it), never from a caller-supplied
 * {@code X-Forwarded-For} hop. Blank remote addr falls back to {@code "unknown"}
 * (T6 filter semantics).
 */
class DocumentControllerTest {

    private DocumentService service;
    private DocumentController controller;

    @BeforeEach
    void setUp() {
        service = mock(DocumentService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser()).thenReturn(new CurrentUser("user-1", "tenant-1",
                "emp@example.com", "Emp", "EMPLOYEE", "ACTIVE", "emp-1", false,
                List.of(), SessionScope.TENANT));
        when(service.downloadDocument(any(), eq("doc-1"), any())).thenReturn(
                new DocumentDownloadResult("f.pdf", "application/pdf", "https://example.test/f.pdf", 0, new byte[0]));
        controller = new DocumentController(service, provider);
    }

    @Test
    void downloadIgnoresSpoofedForwardedForAndUsesRemoteAddr() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenant/documents/doc-1/download");
        request.setRemoteAddr("203.0.113.7");
        request.addHeader("X-Forwarded-For", "1.2.3.4, 5.6.7.8");

        controller.download(request, "doc-1");

        verify(service).downloadDocument(any(), eq("doc-1"), eq("203.0.113.7"));
    }

    @Test
    void downloadFallsBackToUnknownWhenRemoteAddrBlank() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenant/documents/doc-1/download");
        request.setRemoteAddr("");

        controller.download(request, "doc-1");

        verify(service).downloadDocument(any(), eq("doc-1"), eq("unknown"));
    }
}
