package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.ContractorService;
import com.workzenhr.modules.payroll.application.ContractorTdsService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Round-3/V3 endpoint shell tests for {@code GET /tds-26q.txt}: the
 * {@code payroll:read_all} gate resolves tenant from the session (never a
 * client header), the service text is streamed as a {@code text/plain}
 * attachment (the ECR branch pattern from {@code PayrollRunController},
 * W1), and the service's 400 for an invalid fy/quarter propagates
 * unchanged. The provider mock only answers for the exact permission
 * string, so a wrong gate constant fails loudly.
 */
class Contractor26qControllerTest {

    static final String TENANT = "tenant-a";
    static final String SAMPLE_TEXT = "#META|2026-27|2|0|0|0|0|0\r\n";

    final ContractorService contractorService = mock(ContractorService.class);
    final ContractorTdsService tdsService = mock(ContractorTdsService.class);
    final CurrentUserProvider provider = mock(CurrentUserProvider.class);
    final CurrentUser actor = new CurrentUser("user-1", TENANT, "hr@acme.test", "Hr", "ADMIN",
            "ACTIVE", null, false, List.of("*"), SessionScope.TENANT);

    ContractorController controller() {
        when(provider.requireTenantUser("payroll:read_all")).thenReturn(actor);
        return new ContractorController(contractorService, tdsService, provider);
    }

    @Test
    void downloadDelegatesAndStreamsTextPlainAttachment() {
        when(tdsService.build26qTextForActor(TENANT, "2026-27", 2)).thenReturn(SAMPLE_TEXT);

        ResponseEntity<String> response = controller().downloadTds26q("2026-27", 2);

        assertThat(response.getBody()).isEqualTo(SAMPLE_TEXT);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.parseMediaType("text/plain"));
        assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .isEqualTo("attachment; filename=\"contractor-26q-2026-27-q2.txt\"");
        verify(tdsService).build26qTextForActor(TENANT, "2026-27", 2);
    }

    @Test
    void invalidFyOrQuarter400FromServicePropagatesUnchanged() {
        when(tdsService.build26qTextForActor(TENANT, "2026-28", 2))
                .thenThrow(new BusinessException("VALIDATION_FAILED", 400,
                        "Financial year end must be the year after the start (e.g. 2026-27)."));

        assertThatThrownBy(() -> controller().downloadTds26q("2026-28", 2))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.errorCode()).isEqualTo("VALIDATION_FAILED");
                });
    }

    @Test
    void withoutReadAllPermissionRefusesBeforeService() {
        when(provider.requireTenantUser("payroll:read_all"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:read_all"));
        ContractorController gated = new ContractorController(contractorService, tdsService, provider);

        assertThatThrownBy(() -> gated.downloadTds26q("2026-27", 2))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
        verify(tdsService, never()).build26qTextForActor(any(), any(), any());
    }
}
