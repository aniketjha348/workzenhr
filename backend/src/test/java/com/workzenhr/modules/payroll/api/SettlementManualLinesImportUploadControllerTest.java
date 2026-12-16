package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.PayrollRunCreateRequest;
import com.workzenhr.modules.payroll.application.SettlementManualLinesCsvParser;
import com.workzenhr.modules.payroll.application.SettlementManualLinesImportResponse;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.StandardServletMultipartResolver;

/**
 * Wave W6 MockMvc tests for the multipart variant
 * ({@code POST /api/v1/tenant/payroll/runs/settlement-lines/import-csv/upload},
 * form field {@code file}): UTF-8 decode delegated to the same
 * {@link SettlementManualLinesCsvParser} as the V6 raw-body endpoint, the
 * {@code payroll:process} gate running before the parser, the documented
 * empty/1 MB guards, the {@code consumes} contract, and parser
 * whole-request 400 propagation. Standalone MockMvc with the real
 * {@link GlobalExceptionHandler} mirrors {@code GlobalExceptionHandlerTest}
 * (the provider mock only answers for the exact permission string, so a
 * wrong gate constant fails loudly, as in the V6 controller test).
 */
class SettlementManualLinesImportUploadControllerTest {

    private static final String UPLOAD_URL =
            "/api/v1/tenant/payroll/runs/settlement-lines/import-csv/upload";

    private static CurrentUser actor() {
        return new CurrentUser("user-1", "tenant-a", "hr@acme.test", "Hr", "ADMIN",
                "ACTIVE", null, false, List.of("*"), SessionScope.TENANT);
    }

    private static CurrentUserProvider allowingProvider() {
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("payroll:process")).thenReturn(actor());
        return provider;
    }

    private static MockMvc mockMvc(SettlementManualLinesCsvParser parser,
                                   CurrentUserProvider provider) {
        return MockMvcBuilders
                .standaloneSetup(new SettlementManualLinesImportController(parser, provider))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static MockMultipartFile csvFile(String filename, String csvText) {
        return new MockMultipartFile("file", filename, "text/csv",
                csvText.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void uploadDecodesUtf8AndDelegatesToSameParserBehindProcessGate() throws Exception {
        SettlementManualLinesCsvParser parser = mock(SettlementManualLinesCsvParser.class);
        CurrentUserProvider provider = allowingProvider();
        when(parser.parse(anyString())).thenReturn(new SettlementManualLinesImportResponse(
                List.of(new PayrollRunCreateRequest.ManualSettlementLine(
                        "emp-9", new BigDecimal("10"), null, null, null, null, null, null)),
                List.of(), 1));
        String csv = "employeeId,noticePay\nemp-9,10";

        mockMvc(parser, provider)
                .perform(multipart(UPLOAD_URL).file(csvFile("lines.csv", csv)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.imported").value(1))
                .andExpect(jsonPath("$.data.lines[0].employeeId").value("emp-9"))
                .andExpect(jsonPath("$.data.errors").value(hasSize(0)));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(parser).parse(captor.capture());
        assertThat(captor.getValue()).isEqualTo(csv);
        verify(provider).requireTenantUser(eq("payroll:process"));
    }

    @Test
    void uploadThroughRealParserStripsUtf8BomAndDoesNotEnforceExtension() throws Exception {
        // ".txt" filename on purpose: the extension is not enforced (content
        // is king — the parser validates the header). The leading BOM must
        // not break header matching: the UTF-8 decode preserves it as
        // U+FEFF and the parser strips it, exactly as on the raw-body variant.
        String csv = "\uFEFFemployeeId,noticePay\nemp-1,3000\nemp-2,-1";

        mockMvc(new SettlementManualLinesCsvParser(), allowingProvider())
                .perform(multipart(UPLOAD_URL).file(csvFile("lines.txt", csv)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.imported").value(1))
                .andExpect(jsonPath("$.data.lines[0].employeeId").value("emp-1"))
                .andExpect(jsonPath("$.data.errors[0].row").value(3))
                .andExpect(jsonPath("$.data.errors[0].field").value("noticePay"))
                .andExpect(content().string(containsString("\"noticePay\":3000")));
    }

    @Test
    void uploadEmptyFileIs400BeforeParser() throws Exception {
        SettlementManualLinesCsvParser parser = mock(SettlementManualLinesCsvParser.class);

        mockMvc(parser, allowingProvider())
                .perform(multipart(UPLOAD_URL).file(new MockMultipartFile(
                        "file", "empty.csv", "text/csv", new byte[0])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error").value("CSV file is empty."));

        verify(parser, never()).parse(anyString());
    }

    @Test
    void uploadOversizeFileIs400BeforeParser() throws Exception {
        SettlementManualLinesCsvParser parser = mock(SettlementManualLinesCsvParser.class);
        byte[] oversize = new byte[1024 * 1024 + 1];
        Arrays.fill(oversize, (byte) 'a');

        mockMvc(parser, allowingProvider())
                .perform(multipart(UPLOAD_URL).file(new MockMultipartFile(
                        "file", "big.csv", "text/csv", oversize)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error").value("CSV files are limited to 1 MB."));

        verify(parser, never()).parse(anyString());
    }

    @Test
    void uploadWithoutProcessPermissionIs403BeforeParser() throws Exception {
        SettlementManualLinesCsvParser parser = mock(SettlementManualLinesCsvParser.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("payroll:process"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:process"));

        mockMvc(parser, provider)
                .perform(multipart(UPLOAD_URL).file(csvFile("lines.csv", "employeeId\nemp-1")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.FORBIDDEN));

        verify(provider).requireTenantUser(eq("payroll:process"));
        verify(parser, never()).parse(anyString());
    }

    @Test
    void uploadWithWrongContentTypeIs415FromConsumes() throws Exception {
        // Actual behaviour with the shared GlobalExceptionHandler: the
        // consumes=multipart/form-data mismatch is a 415
        // UNSUPPORTED_MEDIA_TYPE (same mapping GlobalExceptionHandlerTest
        // pins for plain-text-vs-JSON), and the handler never runs.
        SettlementManualLinesCsvParser parser = mock(SettlementManualLinesCsvParser.class);

        mockMvc(parser, allowingProvider())
                .perform(post(UPLOAD_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.UNSUPPORTED_MEDIA_TYPE));

        verify(parser, never()).parse(anyString());
    }

    @Test
    void parserWholeRequest400PropagatesFromUpload() throws Exception {
        mockMvc(new SettlementManualLinesCsvParser(), allowingProvider())
                .perform(multipart(UPLOAD_URL).file(csvFile("lines.csv", "noticePay\n10")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error").value("Missing required column(s): employeeId."));
    }

    @Test
    void routeAndConsumesContract() throws Exception {
        RequestMapping classMapping = SettlementManualLinesImportController.class
                .getAnnotation(RequestMapping.class);
        assertThat(classMapping).isNotNull();
        assertThat(classMapping.value())
                .containsExactly("/api/v1/tenant/payroll/runs/settlement-lines");

        Method method = SettlementManualLinesImportController.class
                .getMethod("importSettlementLinesCsvUpload", MultipartFile.class);
        PostMapping post = method.getAnnotation(PostMapping.class);
        assertThat(post).isNotNull();
        assertThat(post.value()).containsExactly("/import-csv/upload");
        assertThat(Arrays.asList(post.consumes()))
                .containsExactly(MediaType.MULTIPART_FORM_DATA_VALUE);

        Parameter parameter = method.getParameters()[0];
        assertThat(parameter.getType()).isEqualTo(MultipartFile.class);
        RequestParam requestParam = parameter.getAnnotation(RequestParam.class);
        assertThat(requestParam).isNotNull();
        assertThat(requestParam.value()).isEqualTo("file");
    }
}
