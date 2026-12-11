package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.TaxCertificateDownloadResult;
import com.workzenhr.modules.payroll.application.TaxCertificateResponse;
import com.workzenhr.modules.payroll.application.TaxCertificateService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Task 12 standalone MockMvc tests for the tax-certificate multipart import
 * (FE FormData contract) and streaming download, mirroring
 * {@code SettlementManualLinesImportUploadControllerTest}: the
 * {@code payroll:process} gate runs before any file bytes are read, an
 * empty / oversize file is a 400 before the service, JSON is refused by
 * {@code consumes} with 415, and download scope is computed here like
 * PayslipController ({@code payroll:read_all}/{@code *} = workspace
 * {@code null}, everyone else bound to their session employee).
 */
class TaxCertificateControllerTest {

    private static final String BASE = "/api/v1/tenant/payroll/tax-certificates";
    private static final String TENANT = "tenant-a";
    private static final String SELF = "emp-self";
    private static final byte[] PDF = "%PDF-1.7 fake-but-magical".getBytes(StandardCharsets.UTF_8);

    private static CurrentUser actor(String employeeId, List<String> permissions) {
        return new CurrentUser("user-1", TENANT, "hr@acme.test", "Hr", "ADMIN",
                "ACTIVE", employeeId, false, permissions, SessionScope.TENANT);
    }

    private static TaxCertificateResponse response() {
        return new TaxCertificateResponse("cert-1", "emp-1", "2026-27", "130",
                "IMPORTED", null, null, null, true, false, "form130.pdf",
                "application/pdf", PDF.length, null, null, null, "cert-old",
                "hr@acme.test", null);
    }

    private static MockMvc mockMvc(TaxCertificateService service, CurrentUserProvider provider) {
        return MockMvcBuilders
                .standaloneSetup(new TaxCertificateController(service, provider))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static MockMultipartFile pdfFile() {
        return new MockMultipartFile("file", "form130.pdf", "application/pdf", PDF);
    }

    @Test
    void multipartImportReturns200EnvelopeAndCapturesParams() throws Exception {
        TaxCertificateService service = mock(TaxCertificateService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("payroll:process"))
                .thenReturn(actor(null, List.of("payroll:process")));
        when(service.importTaxCertificate(eq(TENANT), eq("hr@acme.test"), anyString(),
                anyString(), any(), any(), anyString(), anyString(), any(byte[].class)))
                .thenReturn(response());

        mockMvc(service, provider)
                .perform(multipart(BASE).file(pdfFile())
                        .param("employeeId", "emp-1")
                        .param("financialYear", "2026-27")
                        .param("isDuplicate", "true")
                        .param("annexureIByThisEmployer", "false")
                        .param("supersedesId", "cert-old"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("cert-1"))
                .andExpect(jsonPath("$.data.employeeId").value("emp-1"))
                .andExpect(jsonPath("$.data.financialYear").value("2026-27"))
                .andExpect(jsonPath("$.data.formNumber").value("130"))
                .andExpect(jsonPath("$.data.status").value("IMPORTED"))
                .andExpect(jsonPath("$.data.fileName").value("form130.pdf"))
                .andExpect(jsonPath("$.data.mimeType").value("application/pdf"))
                .andExpect(jsonPath("$.data.sizeBytes").value(PDF.length));

        ArgumentCaptor<String> employeeCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> fyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> supersedesCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> fileNameCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(provider).requireTenantUser(eq("payroll:process"));
        verify(service).importTaxCertificate(eq(TENANT), eq("hr@acme.test"),
                employeeCaptor.capture(), fyCaptor.capture(), eq(Boolean.TRUE),
                eq(Boolean.FALSE), supersedesCaptor.capture(), fileNameCaptor.capture(),
                bytesCaptor.capture());
        assertThat(employeeCaptor.getValue()).isEqualTo("emp-1");
        assertThat(fyCaptor.getValue()).isEqualTo("2026-27");
        assertThat(supersedesCaptor.getValue()).isEqualTo("cert-old");
        assertThat(fileNameCaptor.getValue()).isEqualTo("form130.pdf");
        assertThat(bytesCaptor.getValue()).containsExactly(PDF);
    }

    @Test
    void importWithoutProcessPermissionIs403AndServiceNeverCalled() throws Exception {
        TaxCertificateService service = mock(TaxCertificateService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("payroll:process"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:process"));

        mockMvc(service, provider)
                .perform(multipart(BASE).file(pdfFile())
                        .param("employeeId", "emp-1").param("financialYear", "2026-27"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.FORBIDDEN));

        verify(provider).requireTenantUser(eq("payroll:process"));
        verify(service, never()).importTaxCertificate(any(), any(), any(), any(), any(),
                any(), any(), any(), any(byte[].class));
    }

    @Test
    void importEmptyFileIs400AndServiceNeverCalled() throws Exception {
        TaxCertificateService service = mock(TaxCertificateService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("payroll:process"))
                .thenReturn(actor(null, List.of("payroll:process")));

        mockMvc(service, provider)
                .perform(multipart(BASE)
                        .file(new MockMultipartFile("file", "empty.pdf", "application/pdf",
                                new byte[0]))
                        .param("employeeId", "emp-1").param("financialYear", "2026-27"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error")
                        .value("Attach a certificate file under the `file` field."));

        verify(service, never()).importTaxCertificate(any(), any(), any(), any(), any(),
                any(), any(), any(), any(byte[].class));
    }

    @Test
    void importOversizeFileIs400AndServiceNeverCalled() throws Exception {
        TaxCertificateService service = mock(TaxCertificateService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("payroll:process"))
                .thenReturn(actor(null, List.of("payroll:process")));
        byte[] oversize = new byte[5 * 1024 * 1024 + 1];

        mockMvc(service, provider)
                .perform(multipart(BASE)
                        .file(new MockMultipartFile("file", "big.pdf", "application/pdf",
                                oversize))
                        .param("employeeId", "emp-1").param("financialYear", "2026-27"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error").value("Tax certificates are limited to 5 MB."));

        verify(service, never()).importTaxCertificate(any(), any(), any(), any(), any(),
                any(), any(), any(), any(byte[].class));
    }

    @Test
    void importWithJsonBodyIs415FromConsumes() throws Exception {
        TaxCertificateService service = mock(TaxCertificateService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("payroll:process"))
                .thenReturn(actor(null, List.of("payroll:process")));

        mockMvc(service, provider)
                .perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.UNSUPPORTED_MEDIA_TYPE));

        verify(service, never()).importTaxCertificate(any(), any(), any(), any(), any(),
                any(), any(), any(), any(byte[].class));
    }

    @Test
    void downloadStreamsBytesWithDocumentHeaderSetAndReadAllScope() throws Exception {
        TaxCertificateService service = mock(TaxCertificateService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser())
                .thenReturn(actor("emp-hr", List.of("payroll:read_all")));
        when(service.downloadTaxCertificate(eq(TENANT), isNull(), eq("cert-1")))
                .thenReturn(new TaxCertificateDownloadResult("my cert (final).pdf",
                        "application/pdf", PDF.length, PDF));

        mockMvc(service, provider)
                .perform(get(BASE + "/cert-1/download"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"my_cert__final_.pdf\""))
                .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, String.valueOf(PDF.length)))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", "sandbox"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("Cache-Control", containsString("private")));

        verify(service).downloadTaxCertificate(eq(TENANT), isNull(), eq("cert-1"));
    }

    @Test
    void downloadEssScopeUsesSessionEmployeeId() throws Exception {
        TaxCertificateService service = mock(TaxCertificateService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser()).thenReturn(actor(SELF, List.of("ess:access")));
        when(service.downloadTaxCertificate(eq(TENANT), eq(SELF), eq("cert-1")))
                .thenReturn(new TaxCertificateDownloadResult("form130.pdf",
                        "application/pdf", PDF.length, PDF));

        mockMvc(service, provider)
                .perform(get(BASE + "/cert-1/download"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PDF));

        verify(service).downloadTaxCertificate(eq(TENANT), eq(SELF), eq("cert-1"));
        verify(service, never()).downloadTaxCertificate(eq(TENANT), isNull(), anyString());
    }

    @Test
    void downloadWildcardScopeUsesWorkspaceNull() throws Exception {
        TaxCertificateService service = mock(TaxCertificateService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser()).thenReturn(actor(SELF, List.of("*")));
        when(service.downloadTaxCertificate(eq(TENANT), isNull(), eq("cert-1")))
                .thenReturn(new TaxCertificateDownloadResult("form130.pdf",
                        "application/pdf", PDF.length, PDF));

        mockMvc(service, provider)
                .perform(get(BASE + "/cert-1/download"))
                .andExpect(status().isOk());

        verify(service).downloadTaxCertificate(eq(TENANT), isNull(), eq("cert-1"));
        verify(service, never()).downloadTaxCertificate(eq(TENANT), eq(SELF), anyString());
    }
}
